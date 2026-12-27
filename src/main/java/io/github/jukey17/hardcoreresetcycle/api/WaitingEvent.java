package io.github.jukey17.hardcoreresetcycle.api;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** An event after which the plugin waits for the listeners that ask for it. */
public abstract class WaitingEvent extends RunEvent {
	/** The longest time that the plugin waits. */
	public static final int MAX_WAIT_SECONDS = 30;

	private final List<CompletableFuture<?>> stages = new ArrayList<>();

	WaitingEvent(HardcoreRun run) {
		super(run);
	}

	/**
	 * Delays what follows until the stage completes, normally or not. The stage may complete on any thread.
	 * Call this during the event.
	 */
	public void waitFor(CompletionStage<?> stage) {
		stages.add(stage.toCompletableFuture());
	}

	/** Whether nothing has to be waited for any more. */
	public boolean isReady() {
		return stages.stream().allMatch(CompletableFuture::isDone);
	}
}
