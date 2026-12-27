package io.github.jukey17.hardcoreresetcycle.api;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/** A dead participant is about to be moved to the first view of a survivor, which can be in another dimension. */
public final class SpectateStartEvent extends WaitingEvent {
	private static final HandlerList HANDLERS = new HandlerList();

	private final Player player;

	public SpectateStartEvent(HardcoreRun run, Player player) {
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
