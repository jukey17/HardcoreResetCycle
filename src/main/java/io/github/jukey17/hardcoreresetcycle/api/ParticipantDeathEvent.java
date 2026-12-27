package io.github.jukey17.hardcoreresetcycle.api;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/** A participant died for the first time in the run. Called during the PlayerDeathEvent. */
public final class ParticipantDeathEvent extends RunEvent {
	private static final HandlerList HANDLERS = new HandlerList();

	private final Player player;

	public ParticipantDeathEvent(HardcoreRun run, Player player) {
		super(run);
		this.player = player;
	}

	public Player getPlayer() {
		return player;
	}

	@Override
	public HandlerList getHandlers() {
		return HANDLERS;
	}

	public static HandlerList getHandlerList() {
		return HANDLERS;
	}
}
