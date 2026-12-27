package io.github.jukey17.hardcoreresetcycle;

import java.time.Duration;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Places the dead behind a survivor: once by itself, then whenever they choose one in the spectator menu of
 * the game. Only the dead player is ever moved.
 */
final class Spectating implements Listener {
	private static final int INTRODUCE_SECONDS = 10;
	/** Longer than the notices that the game shows over the right half of the bar after joining. */
	private static final int REMIND_SECONDS = 20;

	private final HardcoreResetPlugin plugin;
	/** How to use the spectator menu of the game. A boss bar, because the chat covers the subtitle and the action bar. */
	private final BossBar hint;
	private final Component title;

	Spectating(HardcoreResetPlugin plugin, Messages messages) {
		this.plugin = plugin;
		hint = BossBar.bossBar(messages.get("spectate-hint"), 1, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
		title = messages.get("spectate-title");
	}

	/** The first view: the survivor nearest to the death, then any survivor in another dimension, then the place of death. */
	void begin(Player dead) {
		Location death = dead.getLastDeathLocation();
		List<Player> survivors = survivors();
		Player target = null;
		if (death != null) {
			target = survivors.stream().filter(s -> s.getWorld().equals(death.getWorld()))
					.min(Comparator.comparingDouble(s -> s.getLocation().distanceSquared(death))).orElse(null);
		}
		if (target == null && !survivors.isEmpty()) {
			target = survivors.get(ThreadLocalRandom.current().nextInt(survivors.size()));
		}
		if (target != null) {
			dead.teleport(behind(target));
		} else if (death != null) {
			World world = death.getWorld();
			dead.teleport(new Location(world, death.getBlockX() + 0.5, View.aboveVoid(death.getBlockY(), world.getMinHeight()),
					death.getBlockZ() + 0.5, dead.getYaw(), dead.getPitch()));
		}
	}

	void introduce(Player dead) {
		dead.showTitle(Title.title(title, Component.empty(),
				Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(2500), Duration.ofMillis(250))));
		showHint(dead, INTRODUCE_SECONDS);
	}

	void remind(Player dead) {
		showHint(dead, REMIND_SECONDS);
	}

	private void showHint(Player dead, int seconds) {
		dead.showBossBar(hint);
		Bukkit.getScheduler().runTaskLater(plugin, () -> dead.hideBossBar(hint), seconds * 20L);
	}

	/** Makes room for the boss bar of the countdown. */
	void hideHints() {
		Bukkit.getOnlinePlayers().forEach(p -> p.hideBossBar(hint));
	}

	/** The menu puts the player inside the target; use the view from behind instead. */
	@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
	void onSpectatorMenu(PlayerTeleportEvent event) {
		if (event.getCause() != PlayerTeleportEvent.TeleportCause.SPECTATE || !mayWatch(event.getPlayer())) {
			return;
		}
		Location to = event.getTo();
		survivors().stream().filter(s -> s.getWorld().equals(to.getWorld()) && s.getLocation().distanceSquared(to) < 0.01).findFirst().ifPresent(target -> {
			event.setCancelled(true);
			UUID player = event.getPlayer().getUniqueId();
			UUID id = target.getUniqueId();
			Bukkit.getScheduler().runTask(plugin, () -> {
				Player viewer = Bukkit.getPlayer(player);
				Player survivor = Bukkit.getPlayer(id);
				if (viewer != null && survivor != null && mayWatch(viewer) && survives(survivor)) {
					viewer.teleport(behind(survivor));
				}
			});
		});
	}

	private boolean mayWatch(Player player) {
		return player.isOnline() && player.getGameMode() == GameMode.SPECTATOR && plugin.run().isPlaced(player.getUniqueId()) && !plugin.closing();
	}

	private boolean survives(Player player) {
		return !plugin.run().isDead(player.getUniqueId()) && player.getGameMode() != GameMode.SPECTATOR;
	}

	private List<Player> survivors() {
		Collection<? extends Player> online = Bukkit.getOnlinePlayers();
		return online.stream().filter(this::survives).map(Player.class::cast).sorted(Comparator.comparing(Player::getName)).toList();
	}

	private static Location behind(Player target) {
		Location eyes = target.getEyeLocation();
		World world = eyes.getWorld();
		View view = View.behind(eyes.getX(), eyes.getY(), eyes.getZ(), eyes.getYaw(),
				(x, y, z) -> new Location(world, x, y, z).getBlock().isPassable());
		return new Location(world, view.x(), view.y(), view.z(), view.yaw(), view.pitch());
	}
}
