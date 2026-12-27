package io.github.jukey17.hardcoreresetcycle.api;

import org.bukkit.event.Event;

/** Something that happened to the run. Every event of this plugin is called on the main thread. */
public abstract class RunEvent extends Event {
	private final HardcoreRun run;

	RunEvent(HardcoreRun run) {
		this.run = run;
	}

	/** The run right after the change. */
	public HardcoreRun getRun() {
		return run;
	}
}
