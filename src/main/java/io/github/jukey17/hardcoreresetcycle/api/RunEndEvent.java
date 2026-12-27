package io.github.jukey17.hardcoreresetcycle.api;

import org.bukkit.event.HandlerList;

/** The countdown is over. After this event everyone is disconnected and the world is reset. */
public final class RunEndEvent extends WaitingEvent {
	private static final HandlerList HANDLERS = new HandlerList();

	public RunEndEvent(HardcoreRun run) {
		super(run);
	}

	@Override
	public HandlerList getHandlers() {
		return HANDLERS;
	}

	public static HandlerList getHandlerList() {
		return HANDLERS;
	}
}
