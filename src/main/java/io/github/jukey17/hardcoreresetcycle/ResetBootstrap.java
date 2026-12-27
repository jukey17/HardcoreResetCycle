package io.github.jukey17.hardcoreresetcycle;

import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import java.io.IOException;

/** Replaces the world of a finished run before the server opens it. */
@SuppressWarnings("UnstableApiUsage")
public final class ResetBootstrap implements PluginBootstrap {
	@Override
	public void bootstrap(BootstrapContext context) {
		try {
			WorldReset.apply(context.getDataDirectory(), text -> context.getLogger().info(text));
		} catch (IOException | RuntimeException e) {
			// The request may still be there; the plugin then lets nobody in.
			context.getLogger().error("cannot replace the world", e);
		}
	}
}
