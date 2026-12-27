package io.github.jukey17.hardcoreresetcycle;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Replaces the world. A running server cannot let go of its main world, so the plugin writes a request, and the
 * bootstrapper carries it out at the next start, before the server opens the world. The request stays until
 * everything is done, so a start that was interrupted continues where it stopped.
 */
final class WorldReset {
	private static final String REQUEST = "reset-request.properties";
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
	private static final Pattern ARCHIVE = Pattern.compile("run-([0-9]{4,10})-[0-9]{8}T[0-9]{6}Z-[0-9]+");

	private static final List<Path> VANILLA = Stream.of("overworld", "the_nether", "the_end").map(d -> Path.of("dimensions", "minecraft", d)).toList();

	private WorldReset() {
	}

	static boolean isRequested(Path data) {
		return Files.exists(data.resolve(REQUEST), LinkOption.NOFOLLOW_LINKS);
	}

	/**
	 * Checks a path of carry-over: it must stay inside the world and must not bring back the finished run. The
	 * game does not start with a directory of its own dimensions that lacks their data, not even for paper-world.yml.
	 */
	static String carryOver(String path) {
		Path p = Path.of(path);
		if (path.isBlank() || p.isAbsolute() || !p.equals(p.normalize()) || p.startsWith("..") || p.startsWith("level.dat")
				|| VANILLA.stream().anyMatch(v -> p.startsWith(v) || v.startsWith(p)) || p.startsWith("session.lock") || p.startsWith("hardcore_reset_cycle")) {
			throw new IllegalArgumentException("invalid carry-over: " + path);
		}
		return path;
	}

	static void request(Path data, Path world, Run run, Instant now, Path archives, int keep, List<String> carryOver) throws IOException {
		Properties p = new Properties();
		p.setProperty("run_id", Integer.toString(run.id));
		p.setProperty("world", world.toAbsolutePath().normalize().toString());
		p.setProperty("archive", archives.toAbsolutePath().normalize()
				.resolve(String.format("run-%04d-%s-%d", run.number, STAMP.format(now), run.id)).toString());
		p.setProperty("keep", Integer.toString(keep));
		p.setProperty("carry_over", String.join("\n", carryOver));
		StringWriter out = new StringWriter();
		p.store(out, "Written by HardcoreResetCycle and carried out when the server starts.");
		Files.createDirectories(data);
		Store.write(data.resolve(REQUEST), out.toString());
	}

	/** Carries out the request, if there is one. Throws and leaves the request when the new world cannot start. */
	static void apply(Path data, Consumer<String> log) throws IOException {
		if (!isRequested(data)) {
			return;
		}
		Properties p = new Properties();
		p.load(new StringReader(Files.readString(data.resolve(REQUEST))));
		int id = Integer.parseInt(required(p, "run_id"));
		int keep = Integer.parseInt(required(p, "keep"));
		Path world = Path.of(required(p, "world"));
		Path archive = Path.of(required(p, "archive"));
		List<String> carryOver = required(p, "carry_over").lines().map(WorldReset::carryOver).toList();
		if (!world.isAbsolute() || !archive.isAbsolute() || archive.startsWith(world)) {
			throw new IOException("invalid paths in the reset request");
		}

		if (!holds(archive, id)) {
			if (Files.exists(archive, LinkOption.NOFOLLOW_LINKS) || !holds(world, id)) {
				throw new IOException("not the world of run " + id + ", or a link: " + world);
			}
			Files.createDirectories(archive.getParent());
			// Fails, and changes nothing, when the archive is on another disk.
			Files.move(world, archive, StandardCopyOption.ATOMIC_MOVE);
			log.accept("moved " + world + " to " + archive);
		} else if (holds(world, id)) {
			throw new IOException("the world of run " + id + " is also in " + archive);
		}
		for (String path : carryOver) {
			if (Files.exists(archive.resolve(path), LinkOption.NOFOLLOW_LINKS)) {
				copy(archive.resolve(path), world.resolve(path));
				log.accept("copied " + path + " to the new world");
			}
		}
		Files.delete(data.resolve(REQUEST));
		if (keep >= 0) {
			prune(archive.getParent(), keep, log);
		}
	}

	private static String required(Properties p, String key) throws IOException {
		String value = p.getProperty(key);
		if (value == null) {
			throw new IOException("missing " + key + " in the reset request");
		}
		return value;
	}

	/** Whether this is a real directory with the world of the finished run. */
	private static boolean holds(Path world, int id) throws IOException {
		if (!Files.isDirectory(world, LinkOption.NOFOLLOW_LINKS)) {
			return false;
		}
		Run run = Store.load(world);
		return run != null && run.id == id && run.decided() != null;
	}

	private static void copy(Path from, Path to) throws IOException {
		Files.createDirectories(to.getParent());
		Files.walkFileTree(from, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) throws IOException {
				Files.createDirectories(to.resolve(from.relativize(dir).toString()));
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
				Path target = file.equals(from) ? to : to.resolve(from.relativize(file).toString());
				Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES, LinkOption.NOFOLLOW_LINKS);
				return FileVisitResult.CONTINUE;
			}
		});
	}

	/** Deletes the oldest archives. Only directories with the name and the run file of an archive count. */
	private static void prune(Path archives, int keep, Consumer<String> log) throws IOException {
		List<Path> found = new ArrayList<>();
		try (var entries = Files.newDirectoryStream(archives)) {
			for (Path entry : entries) {
				if (isArchive(entry)) {
					found.add(entry);
				}
			}
		}
		found.sort(Comparator.comparingInt(WorldReset::number).reversed());
		for (Path old : found.subList(Math.min(keep, found.size()), found.size())) {
			delete(old);
			log.accept("deleted the old archive " + old);
		}
	}

	private static boolean isArchive(Path path) {
		try {
			String name = path.getFileName().toString();
			return ARCHIVE.matcher(name).matches() && holds(path, Integer.parseInt(name.substring(name.lastIndexOf('-') + 1)));
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}

	private static int number(Path archive) {
		return Integer.parseInt(archive.getFileName().toString().split("-")[1]);
	}

	/** Does not follow links, so nothing outside the archive is deleted. */
	private static void delete(Path root) throws IOException {
		Files.walkFileTree(root, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
				Files.delete(file);
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult postVisitDirectory(Path dir, IOException e) throws IOException {
				if (e != null) {
					throw e;
				}
				Files.delete(dir);
				return FileVisitResult.CONTINUE;
			}
		});
	}
}
