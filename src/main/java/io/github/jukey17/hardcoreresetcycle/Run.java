package io.github.jukey17.hardcoreresetcycle;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One run: who joined, who died, whether the End was entered, and whether the reset is decided.
 * No Bukkit types, so the rules and the file format are unit tested. The run is saved inside the world
 * directory, so a new world starts a new run and a restored world continues its own.
 */
final class Run {
	enum Reason {
		FIRST_DEATH("reason-first-death"), ALL_DEAD("reason-all-dead"), FORCED("reason-forced");

		/** The key of the message. */
		final String message;

		Reason(String message) {
			this.message = message;
		}
	}

	/** position is null when it is unknown. */
	record Death(UUID id, String name, Instant time, Position position) {
	}

	record Position(String world, int x, int y, int z) {
	}

	/** Random, so that a reset can check that it moves the world it was requested for. */
	final int id;
	/** Counts the runs of this server from 1. */
	final int number;
	final Instant started;
	private final Set<UUID> joined = new LinkedHashSet<>();
	private final Set<UUID> placed = new LinkedHashSet<>();
	private final List<Death> deaths = new ArrayList<>();
	private Instant endEntered;
	private Reason decided;
	/** The text of another plugin for a forced reset, or null. */
	private String forcedReason;
	private boolean requested;

	Run(int id, int number, Instant started) {
		if (id < 1 || number < 1) {
			throw new IllegalArgumentException("invalid run id or number");
		}
		this.id = id;
		this.number = number;
		this.started = started;
	}

	/** Whether the player is new. Nobody becomes a participant once the reset is decided. */
	boolean join(UUID player) {
		return decided == null && joined.add(player);
	}

	/** Whether this was the first time anyone entered the End. */
	boolean enterEnd(Instant now) {
		if (endEntered != null) {
			return false;
		}
		endEntered = now;
		return true;
	}

	/** Whether this was the player's first death in the run. */
	boolean die(Death death) {
		if (isDead(death.id())) {
			return false;
		}
		join(death.id());
		deaths.add(death);
		return true;
	}

	/** Decides the reset when it is due. The decision is final. Returns whether it was made by this call. */
	boolean decide(Rule rule) {
		boolean all = rule.needsAll(endEntered != null);
		if (decided != null || deaths.isEmpty() || all && deaths.size() < joined.size()) {
			return false;
		}
		decided = all ? Reason.ALL_DEAD : Reason.FIRST_DEATH;
		return true;
	}

	/** Decides the reset whoever is alive. Returns whether it was made by this call. */
	boolean force(String reason) {
		if (decided != null) {
			return false;
		}
		decided = Reason.FORCED;
		// One line of the run file.
		forcedReason = reason == null || reason.isBlank() ? null : reason.replaceAll("\\R", " ").strip();
		return true;
	}

	Reason decided() {
		return decided;
	}

	String forcedReason() {
		return forcedReason;
	}

	/** Sets the time of the deaths from index on. The server logs the death message only after the death event. */
	void stamp(int from, Instant now) {
		deaths.subList(from, deaths.size()).replaceAll(d -> new Death(d.id(), d.name(), now, d.position()));
	}

	/** Whether the reset was handed over to the next start of the server. */
	boolean requested() {
		return requested;
	}

	void markRequested() {
		requested = true;
	}

	boolean isDead(UUID player) {
		return deaths.stream().anyMatch(d -> d.id().equals(player));
	}

	/** Whether this is the first time the dead player starts watching. */
	boolean place(UUID player) {
		return placed.add(player);
	}

	boolean isPlaced(UUID player) {
		return placed.contains(player);
	}

	int joinedCount() {
		return joined.size();
	}

	Set<UUID> joined() {
		return Collections.unmodifiableSet(new LinkedHashSet<>(joined));
	}

	List<Death> deaths() {
		return List.copyOf(deaths);
	}

	boolean endEntered() {
		return endEntered != null;
	}

	/** null while nobody has entered the End. */
	Instant endEnteredAt() {
		return endEntered;
	}

	/** The file inside the world directory. */
	String save() {
		StringBuilder out = new StringBuilder("run_id=" + id + "\nnumber=" + number + "\nstarted=" + started + "\n");
		if (endEntered != null) {
			out.append("end_entered=").append(endEntered).append('\n');
		}
		joined.forEach(p -> out.append("joined=").append(p).append('\n'));
		deaths.forEach(d -> out.append("death=").append(d.id()).append(' ').append(d.time()).append(' ').append(d.name()).append('\n'));
		deaths.stream().filter(d -> d.position() != null).forEach(d -> out.append("death_pos=").append(d.id()).append(' ').append(d.position().world())
				.append(' ').append(d.position().x()).append(' ').append(d.position().y()).append(' ').append(d.position().z()).append('\n'));
		placed.forEach(p -> out.append("placed=").append(p).append('\n'));
		if (decided != null) {
			out.append("decided=").append(decided).append('\n');
		}
		if (forcedReason != null) {
			out.append("forced_reason=").append(forcedReason).append('\n');
		}
		if (requested) {
			out.append("requested=true\n");
		}
		return out.append("end\n").toString();
	}

	/** Throws IllegalArgumentException (or another RuntimeException of the parsers) for a damaged file. */
	static Run load(String text) {
		List<String> lines = text.lines().toList();
		if (lines.size() < 4 || !lines.getLast().equals("end") || !text.endsWith("\n")) {
			throw new IllegalArgumentException("incomplete run file");
		}
		Run run = new Run(Integer.parseInt(value(lines.get(0), "run_id")), Integer.parseInt(value(lines.get(1), "number")),
				Instant.parse(value(lines.get(2), "started")));
		Map<UUID, Position> positions = new HashMap<>();
		for (String line : lines.subList(3, lines.size() - 1)) {
			String key = line.substring(0, Math.max(0, line.indexOf('=')));
			String value = line.substring(key.length() + 1);
			switch (key) {
				case "end_entered" -> run.endEntered = Instant.parse(value);
				case "joined" -> run.joined.add(UUID.fromString(value));
				case "placed" -> run.placed.add(UUID.fromString(value));
				case "death" -> run.deaths.add(death(value.split(" ", 3)));
				case "death_pos" -> {
					String[] f = value.split(" ");
					if (f.length != 5) {
						throw new IllegalArgumentException("invalid position in the run file");
					}
					positions.put(UUID.fromString(f[0]), new Position(f[1], Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4])));
				}
				case "forced_reason" -> run.forcedReason = value;
				case "decided" -> run.decided = Reason.valueOf(value);
				case "requested" -> run.requested = Boolean.parseBoolean(value);
				default -> throw new IllegalArgumentException("unknown line in the run file: " + line);
			}
		}
		run.deaths.replaceAll(d -> new Death(d.id(), d.name(), d.time(), positions.get(d.id())));
		return run;
	}

	private static Death death(String[] f) {
		if (f.length != 3) {
			throw new IllegalArgumentException("invalid death in the run file");
		}
		return new Death(UUID.fromString(f[0]), f[2], Instant.parse(f[1]), null);
	}

	private static String value(String line, String key) {
		if (!line.startsWith(key + "=")) {
			throw new IllegalArgumentException("missing " + key + " in the run file");
		}
		return line.substring(key.length() + 1);
	}
}
