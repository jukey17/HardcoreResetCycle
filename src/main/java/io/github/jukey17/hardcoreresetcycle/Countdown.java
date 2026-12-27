package io.github.jukey17.hardcoreresetcycle;

import java.time.Duration;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitRunnable;

/** Shows the last seconds of a run to everyone, then hands over to the plugin. */
final class Countdown extends BukkitRunnable {
	/** Titles show the number, with a sound, from here; before that the title says that the world is reset. */
	private static final int NUMBERS = 5;
	private static final int NAMES = 5;

	private final Messages messages;
	private final Component cause;
	private final Component summary;
	private final Runnable finished;
	private final int seconds;
	private final BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
	private int left;

	Countdown(Messages messages, Run run, String label, int seconds, Runnable finished) {
		this.messages = messages;
		this.cause = messages.get("countdown-subtitle", messages.reason(run));
		this.summary = messages.get("countdown-actionbar", messages.names(run, NAMES), Messages.value("label", label));
		this.finished = finished;
		this.seconds = seconds;
		this.left = seconds;
	}

	@Override
	public void run() {
		Audience all = Audience.audience(Bukkit.getOnlinePlayers());
		if (left == 0) {
			cancel();
			all.hideBossBar(bar);
			finished.run();
			return;
		}
		bar.name(messages.get("countdown-bar", Messages.value("seconds", left)));
		bar.progress((float) left / seconds);
		all.showBossBar(bar);
		all.sendActionBar(summary);
		if (left <= NUMBERS) {
			all.showTitle(title(messages.get("countdown-number", Messages.value("seconds", left)), 1));
			all.playSound(Sound.sound(Key.key("block.note_block.pling"), Sound.Source.MASTER, 1, 1.5f));
		} else if (left == seconds) {
			all.showTitle(title(messages.get("countdown-title"), Math.min(5, seconds - NUMBERS)));
		}
		left--;
	}

	private Title title(Component text, int shown) {
		// A little longer than the next update, so that the title does not blink.
		return Title.title(text, cause, Title.Times.times(Duration.ZERO, Duration.ofMillis(shown * 1000L + 250), Duration.ofMillis(250)));
	}
}
