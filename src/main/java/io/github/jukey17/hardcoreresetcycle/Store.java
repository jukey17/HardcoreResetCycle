package io.github.jukey17.hardcoreresetcycle;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/** The run file inside a world directory, and the number of the last run in the plugin's own directory. */
final class Store {
	/** Marks a world directory as one that this plugin manages. Only such a directory is ever moved or deleted. */
	private static final String RUN = "hardcore_reset_cycle/run";

	private Store() {
	}

	/** null when the world has no run. */
	static Run load(Path world) throws IOException {
		Path run = world.resolve(RUN);
		return Files.exists(run) ? Run.load(Files.readString(run)) : null;
	}

	static void save(Path world, Run run) throws IOException {
		Files.createDirectories(world.resolve(RUN).getParent());
		write(world.resolve(RUN), run.save());
	}

	/** The number for a new run. */
	static int nextNumber(Path data) throws IOException {
		Path last = data.resolve("last-run");
		int number = Files.exists(last) ? Math.addExact(Integer.parseInt(Files.readString(last).strip()), 1) : 1;
		Files.createDirectories(data);
		write(last, number + "\n");
		return number;
	}

	/** Replaces the file at once, so that a crash leaves the old or the new content. */
	static void write(Path path, String text) throws IOException {
		Path temp = path.resolveSibling("." + path.getFileName() + ".tmp");
		try (FileChannel out = FileChannel.open(temp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
			ByteBuffer data = ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8));
			while (data.hasRemaining()) {
				out.write(data);
			}
			out.force(true);
		}
		Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
	}
}
