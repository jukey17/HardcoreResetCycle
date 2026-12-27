package io.github.jukey17.hardcoreresetcycle.api;

import org.bukkit.event.HandlerList;

/**
 * Asks another plugin to reset the world. Called only with <code>after-reset: external</code>, when everyone has been
 * disconnected. This plugin then neither moves the world nor stops the server; nobody can join until the server
 * starts with another world. Call {@link #accept()} once your side has safely taken over, for example has written
 * a request for a script. While nobody accepts, the event is called again every 10 seconds.
 */
public final class WorldResetEvent extends RunEvent {
	private static final HandlerList HANDLERS = new HandlerList();

	private boolean accepted;

	public WorldResetEvent(HardcoreRun run) {
		super(run);
	}

	public void accept() {
		accepted = true;
	}

	public boolean isAccepted() {
		return accepted;
	}

	@Override
	public HandlerList getHandlers() {
		return HANDLERS;
	}

	public static HandlerList getHandlerList() {
		return HANDLERS;
	}
}
