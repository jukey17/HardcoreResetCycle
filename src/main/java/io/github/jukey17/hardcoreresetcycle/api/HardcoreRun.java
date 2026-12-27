package io.github.jukey17.hardcoreresetcycle.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The state of a run at one moment. It does not change afterwards.
 *
 * @param id random, and different for every run
 * @param number counts the runs of this server from 1
 * @param participants everyone who has joined during the run, in order
 * @param deaths the first death of each participant, in order
 * @param endEntered when a participant first entered the End
 * @param reason why the run is over; empty while it goes on
 * @param handedOver whether the countdown is over and the reset was handed over
 */
public record HardcoreRun(int id, int number, Instant started, long seed, Set<UUID> participants, List<Death> deaths,
		Optional<Instant> endEntered, Optional<Reason> reason, boolean handedOver) {
	/** Why a run is over. */
	public enum Reason {
		/** One participant died while one death was enough. */
		FIRST_DEATH,
		/** Every participant died. */
		ALL_DEAD,
		/** A command or another plugin ended the run. */
		FORCED
	}

	/**
	 * @param time the tick after the death, so that the death message is in the log at or before this time;
	 *     during the ParticipantDeathEvent still the time of the death itself
	 * @param position empty when the place is unknown
	 */
	public record Death(UUID player, String name, Instant time, Optional<Position> position) {
	}

	/** @param world the key of the world, such as minecraft:overworld */
	public record Position(String world, int x, int y, int z) {
	}

	public boolean isDead(UUID player) {
		return deaths.stream().anyMatch(d -> d.player().equals(player));
	}
}
