package io.github.jukey17.hardcoreresetcycle.api;

import org.bukkit.event.HandlerList;

/** Called after every change of the run was saved. Read the run from {@link HardcoreReset#run()} when your plugin is enabled. */
public final class RunChangeEvent extends RunEvent {
	private static final HandlerList HANDLERS = new HandlerList();

	public RunChangeEvent(HardcoreRun run) {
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
