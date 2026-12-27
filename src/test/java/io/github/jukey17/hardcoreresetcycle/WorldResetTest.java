package io.github.jukey17.hardcoreresetcycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldResetTest {
	@TempDir
	Path root;
	private Path data;
	private Path world;
	private Path archives;
	private Instant now = Instant.EPOCH;
	private final List<String> log = new ArrayList<>();

	@BeforeEach
	void directories() throws IOException {
		data = root.resolve("plugins/x");
		world = root.resolve("world");
		archives = root.resolve("archives");
		write(root.resolve("other/level.dat"), "other");
	}

	private static void write(Path path, String text) throws IOException {
		Files.createDirectories(path.getParent());
		Files.writeString(path, text);
	}

	private Run finished(int id) throws IOException {
		write(world.resolve("level.dat"), "level " + id);
		Run run = new Run(id, id, Instant.EPOCH);
		run.die(new Run.Death(new UUID(0, 1), "p", Instant.EPOCH, null));
		run.decide(Rule.FIRST_DEATH);
		Store.save(world, run);
		return run;
	}

	private void request(Run run, int keep, String... carryOver) throws IOException {
		WorldReset.request(data, world, run, now, archives, keep, List.of(carryOver));
	}

	private void apply() throws IOException {
		WorldReset.apply(data, log::add);
	}

	private List<String> archived() throws IOException {
		if (!Files.exists(archives)) {
			return List.of();
		}
		try (var files = Files.list(archives)) {
			return files.map(p -> p.getFileName().toString()).sorted().toList();
		}
	}

	@Test
	void withoutARequestNothingHappens() throws IOException {
		finished(1);
		apply();
		assertTrue(Files.exists(world.resolve("level.dat")));
		assertEquals(List.of(), archived());
	}

	@Test
	void theWorldIsMovedAndOnlyTheListIsCopied() throws IOException {
		Run run = finished(1);
		write(world.resolve("datapacks/a/pack.mcmeta"), "pack");
		write(world.resolve("dimensions/minecraft/lobby/region/r"), "lobby");
		write(world.resolve("dimensions/minecraft/overworld/region/r"), "region");
		request(run, -1, "datapacks", "dimensions/minecraft/lobby", "missing");
		apply();
		assertEquals(List.of("run-0001-19700101T000000Z-1"), archived());
		assertEquals("level 1", Files.readString(archives.resolve(archived().getFirst()).resolve("level.dat")));
		assertEquals("pack", Files.readString(world.resolve("datapacks/a/pack.mcmeta")));
		assertEquals("lobby", Files.readString(world.resolve("dimensions/minecraft/lobby/region/r")));
		assertFalse(Files.exists(world.resolve("dimensions/minecraft/overworld")));
		assertFalse(Files.exists(world.resolve("level.dat")));
		assertEquals("other", Files.readString(root.resolve("other/level.dat")));
		assertFalse(WorldReset.isRequested(data));
	}

	@Test
	void anInterruptedResetContinues() throws IOException {
		Run run = finished(1);
		write(world.resolve("datapacks/a"), "pack");
		request(run, -1, "datapacks");
		Path request = data.resolve("reset-request.properties");
		String text = Files.readString(request);
		apply();
		Files.delete(world.resolve("datapacks/a"));
		Files.writeString(request, text);
		apply();
		assertEquals("pack", Files.readString(world.resolve("datapacks/a")));
		assertEquals(1, archived().size());
	}

	@Test
	void aWorldRestoredFromItsArchiveCanBeResetAgain() throws IOException {
		request(finished(1), -1);
		apply();
		now = now.plusSeconds(1);
		request(finished(1), -1);
		apply();
		assertEquals(List.of("run-0001-19700101T000000Z-1", "run-0001-19700101T000001Z-1"), archived());
	}

	@Test
	void anotherWorldIsLeftAlone() throws IOException {
		request(finished(1), 0);
		Store.save(world, new Run(2, 2, Instant.EPOCH));
		assertThrows(IOException.class, this::apply);
		assertTrue(Files.exists(world.resolve("level.dat")));
		assertTrue(WorldReset.isRequested(data));
		assertEquals(List.of(), archived());
	}

	@Test
	void aRunThatGoesOnIsLeftAlone() throws IOException {
		Run run = finished(1);
		request(run, 0);
		Store.save(world, new Run(1, 1, Instant.EPOCH));
		assertThrows(IOException.class, this::apply);
		assertTrue(Files.exists(world.resolve("level.dat")));
	}

	@Test
	void aLinkIsNotFollowed() throws IOException {
		Run run = finished(1);
		request(run, 0);
		Files.move(world, root.resolve("elsewhere"));
		Files.createSymbolicLink(world, root.resolve("elsewhere"));
		assertThrows(IOException.class, this::apply);
		assertTrue(Files.exists(root.resolve("elsewhere/level.dat")));
	}

	@Test
	void onlyOldArchivesAreDeleted() throws IOException {
		write(archives.resolve("mine/level.dat"), "x");
		write(archives.resolve("run-0000-19700101T000000Z-9/level.dat"), "no run file");
		for (int i = 1; i <= 4; i++) {
			Run run = finished(i);
			if (i == 1) {
				Files.createSymbolicLink(world.resolve("link"), root.resolve("other"));
			}
			request(run, 2);
			apply();
		}
		assertEquals(List.of("mine", "run-0000-19700101T000000Z-9", "run-0003-19700101T000000Z-3", "run-0004-19700101T000000Z-4"), archived());
		assertTrue(Files.exists(root.resolve("other/level.dat")));
	}

	@Test
	void keepingNoneDeletesTheFinishedWorld() throws IOException {
		request(finished(1), 0);
		apply();
		assertEquals(List.of(), archived());
		assertFalse(Files.exists(world));
	}

	@Test
	void carryOverStaysInsideTheWorld() {
		for (String bad : List.of("", "/etc", "../other", "a/../../other", "level.dat", "hardcore_reset_cycle/run", ".", "dimensions", "dimensions/minecraft",
				"dimensions/minecraft/overworld/paper-world.yml")) {
			assertThrows(IllegalArgumentException.class, () -> WorldReset.carryOver(bad), bad);
		}
		assertEquals("datapacks", WorldReset.carryOver("datapacks"));
	}

	@Test
	void runsAreNumbered() throws IOException {
		assertEquals(1, Store.nextNumber(data));
		assertEquals(2, Store.nextNumber(data));
	}
}
