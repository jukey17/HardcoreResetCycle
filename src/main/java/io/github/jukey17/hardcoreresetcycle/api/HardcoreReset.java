package io.github.jukey17.hardcoreresetcycle.api;

/**
 * Lets other plugins read and end the run. Get it from the ServicesManager when your plugin is enabled, after this
 * one. It is not registered when this plugin could not start a run; nobody can join then. Use it on the main thread only.
 */
public interface HardcoreReset {
	/** The run as it is now. */
	HardcoreRun run();

	/**
	 * Ends the run, whoever is alive, and starts the countdown.
	 *
	 * @param reason shown to the players as it is, or null for the message of /hardcore reset confirm
	 * @return false, and nothing happens, when the run was already over
	 */
	boolean reset(String reason);

	/** Sets the text for &lt;label&gt; in the messages. It is the number of the run until this is called, and again after null. Not saved. */
	void setLabel(String label);
}
