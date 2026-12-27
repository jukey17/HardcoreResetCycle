package io.github.jukey17.hardcoreresetcycle;

import io.github.jukey17.hardcoreresetcycle.api.HardcoreReset;
import io.github.jukey17.hardcoreresetcycle.api.HardcoreRun;
import io.github.jukey17.hardcoreresetcycle.api.ParticipantDeathEvent;
import io.github.jukey17.hardcoreresetcycle.api.RunChangeEvent;
import io.github.jukey17.hardcoreresetcycle.api.RunEndEvent;
import io.github.jukey17.hardcoreresetcycle.api.SpectateStartEvent;
import io.github.jukey17.hardcoreresetcycle.api.WaitingEvent;
import io.github.jukey17.hardcoreresetcycle.api.WorldResetEvent;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Decides when a run is over, announces it, and stops the server so that ResetBootstrap can replace the world. */
public final class HardcoreResetPlugin extends JavaPlugin implements Listener {
	private static final long SECOND = 20;
	private static final String RESET = "hardcoreresetcycle.reset";
	private static final String EXEMPT = "hardcoreresetcycle.exempt";

	private Settings settings;
	private Messages messages;
	private Spectating spectating;
	private Path world;
	private Run run;
	/** Shown for the run in the messages; another plugin can replace it. */
	private String label;
	/** Deaths before this index have been announced. */
	private int handled;
	/** Read by the login threads. True from the decision until the server stops. */
	private volatile boolean closing;
	/** Read by the login threads. */
	private volatile Component refusal = Component.text("The server cannot start a new run. Please tell an administrator.");
	private boolean counting;
	private boolean unsaved;
	private String saveError;

	@Override
	public void onEnable() {
		getServer().getPluginManager().registerEvents(new Refuse(), this);
		Path data = getDataFolder().toPath();
		boolean started;
		try {
			saveDefaultConfig();
			settings = Settings.of(getConfig());
			messages = new Messages(this, settings.language());
			refusal = messages.get("broken");
			world = getServer().getLevelDirectory();
			if (WorldReset.isRequested(data)) {
				throw new IOException("the world of the finished run was not replaced; see the error above");
			}
			run = Store.load(world);
			started = run == null;
			if (started) {
				run = new Run(ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE), Store.nextNumber(data), Instant.now());
				getLogger().info("run " + run.number + " starts, seed " + Bukkit.getWorlds().getFirst().getSeed());
			}
			Store.save(world, run);
		} catch (IOException | InvalidConfigurationException | RuntimeException e) {
			// A death would not end the run, so nobody may play. The server stays up: stopping it would make a
			// start script with a loop start it again and again.
			closing = true;
			getLogger().log(Level.SEVERE, "nobody can join until this is fixed and the server is restarted", e);
			return;
		}
		refusal = messages.get("refused");
		handled = run.deaths().size();
		label = Integer.toString(run.number);
		spectating = new Spectating(this, messages);
		getServer().getPluginManager().registerEvents(this, this);
		getServer().getPluginManager().registerEvents(spectating, this);
		registerCommand("hardcore", "Shows or ends the run", new HardcoreCommand());
		getServer().getServicesManager().register(HardcoreReset.class, new Api(), this, ServicePriority.Normal);
		warn();
		Bukkit.getScheduler().runTaskTimer(this, () -> {
			if (unsaved) {
				save();
			}
		}, SECOND, SECOND);
		if (started) {
			// In the first tick, when every plugin and its commands are there.
			Bukkit.getScheduler().runTask(this, () -> settings.commands().forEach(c -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c)));
		}
		if (run.requested()) {
			// The world of a finished run was put back, for example from the archive.
			closing = true;
			getLogger().warning("this world belongs to a finished run, so nobody can join; /hardcore reset confirm replaces it with a new one");
		} else if (run.decided() != null) {
			// Decided, but the server stopped before the request. In the first tick, when every plugin is there.
			closing = true;
			Bukkit.getScheduler().runTask(this, this::close);
		}
	}

	private void warn() {
		if (!Bukkit.isHardcore()) {
			getLogger().warning("hardcore=true is not set in server.properties; deaths count, but the game does not show hardcore hearts");
		}
		if (settings.after() == Settings.AfterReset.EXTERNAL) {
			return;
		}
		Path level = world.toAbsolutePath().normalize();
		for (World w : Bukkit.getWorlds()) {
			Path path = w.getWorldPath().toAbsolutePath().normalize();
			boolean vanilla = List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end").contains(w.getKey().asString());
			if (!vanilla && path.startsWith(level) && settings.carryOver().stream().noneMatch(c -> path.startsWith(level.resolve(c)))) {
				getLogger().warning(w.getKey() + " is inside the world directory and will be archived with it; to keep it, add this to carry-over: "
						+ level.relativize(path).toString().replace('\\', '/'));
			}
		}
	}

	Run run() {
		return run;
	}

	boolean closing() {
		return closing;
	}

	private HardcoreRun snapshot() {
		return new HardcoreRun(run.id, run.number, run.started, Bukkit.getWorlds().getFirst().getSeed(), run.joined(),
				run.deaths().stream().map(d -> new HardcoreRun.Death(d.id(), d.name(), d.time(),
						Optional.ofNullable(d.position()).map(p -> new HardcoreRun.Position(p.world(), p.x(), p.y(), p.z())))).toList(),
				Optional.ofNullable(run.endEnteredAt()), Optional.ofNullable(run.decided()).map(r -> HardcoreRun.Reason.valueOf(r.name())), run.requested());
	}

	/** Saves the run and tells other plugins about the change. */
	private void changed() {
		save();
		new RunChangeEvent(snapshot()).callEvent();
	}

	/** Calls the event and goes on when its listeners are ready: at once, or in a later tick. */
	private void await(WaitingEvent event, Runnable then) {
		event.callEvent();
		if (event.isReady()) {
			then.run();
			return;
		}
		new BukkitRunnable() {
			private int left = WaitingEvent.MAX_WAIT_SECONDS * (int) SECOND;

			@Override
			public void run() {
				boolean ready = event.isReady();
				if (!ready && --left > 0) {
					return;
				}
				cancel();
				if (!ready) {
					getLogger().warning("going on although a plugin is not ready after " + WaitingEvent.MAX_WAIT_SECONDS + " s: " + event.getEventName());
				}
				then.run();
			}
		}.runTaskTimer(this, 1, 1);
	}

	/** A failure is logged once and tried again every second; the game goes on with the run in memory. */
	private void save() {
		try {
			Store.save(world, run);
			unsaved = false;
			saveError = null;
		} catch (IOException e) {
			if (!e.toString().equals(saveError)) {
				getLogger().log(Level.SEVERE, "cannot save the run", e);
			}
			unsaved = true;
			saveError = e.toString();
		}
	}

	@EventHandler(priority = EventPriority.MONITOR)
	void onJoin(PlayerJoinEvent event) {
		Player player = event.getPlayer();
		if (closing) {
			// Passed the login check just before the reset was decided.
			Bukkit.getScheduler().runTask(this, () -> player.kick(refusal));
			return;
		}
		if (run.isDead(player.getUniqueId())) {
			// After a crash the player data can be older than the death. A player still on the death screen respawns.
			Bukkit.getScheduler().runTask(this, () -> watch(player));
			return;
		}
		if (!player.hasPermission(EXEMPT) && run.join(player.getUniqueId())) {
			changed();
		}
		checkEnd(player);
	}

	@EventHandler(priority = EventPriority.MONITOR)
	void onChangedWorld(PlayerChangedWorldEvent event) {
		checkEnd(event.getPlayer());
	}

	private void checkEnd(Player player) {
		if (player.getWorld().getEnvironment() == World.Environment.THE_END && !player.hasPermission(EXEMPT) && run.enterEnd(Instant.now())) {
			changed();
			if (!closing && settings.rule() == Rule.FIRST_DEATH_UNTIL_END) {
				Bukkit.broadcast(messages.get("end-entered"));
			}
		}
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	void onDeath(PlayerDeathEvent event) {
		Player player = event.getPlayer();
		if (player.hasPermission(EXEMPT)) {
			return;
		}
		// A death in the End counts under the rule of the End, whichever event came first.
		checkEnd(player);
		Location at = player.getLocation();
		if (!run.die(new Run.Death(player.getUniqueId(), player.getName(), Instant.now(),
				new Run.Position(at.getWorld().getKey().asString(), at.getBlockX(), at.getBlockY(), at.getBlockZ())))) {
			return;
		}
		// Decided at once: a player who enters the End or joins later in this tick must not change the outcome.
		run.decide(settings.rule());
		closing = run.decided() != null;
		// Saved before anything else can happen, so a disconnect or a crash does not lose the death.
		changed();
		new ParticipantDeathEvent(snapshot(), player).callEvent();
		Bukkit.getScheduler().runTask(this, this::handleDeaths);
	}

	/** Runs in the tick after the deaths, once for all deaths of one tick. */
	private void handleDeaths() {
		int dead = run.deaths().size();
		if (dead == handled) {
			return;
		}
		run.stamp(handled, Instant.now());
		handled = dead;
		changed();
		if (closing) {
			close();
		} else {
			Bukkit.broadcast(messages.get("death-continues", Messages.value("joined", run.joinedCount()), Messages.value("dead", dead)));
		}
	}

	@EventHandler(priority = EventPriority.MONITOR)
	void onRespawn(PlayerRespawnEvent event) {
		Player player = event.getPlayer();
		if (run.isDead(player.getUniqueId())) {
			// Hardcore mode makes the player a spectator only after this event.
			Bukkit.getScheduler().runTask(this, () -> watch(player));
		}
	}

	private void watch(Player player) {
		if (!player.isOnline() || player.isDead()) {
			return;
		}
		player.setGameMode(GameMode.SPECTATOR);
		if (run.isPlaced(player.getUniqueId())) {
			if (!closing) {
				spectating.remind(player);
			}
			return;
		}
		await(new SpectateStartEvent(snapshot(), player), () -> startWatching(player));
	}

	private void startWatching(Player player) {
		if (!player.isOnline() || player.isDead()) {
			return;
		}
		if (run.place(player.getUniqueId())) {
			save();
			spectating.begin(player);
			if (!closing) {
				spectating.introduce(player);
			}
		}
	}

	/** Starts the countdown of a decided reset, once. */
	private void close() {
		closing = true;
		if (counting) {
			return;
		}
		counting = true;
		spectating.hideHints();
		Bukkit.broadcast(messages.get("decided", messages.reason(run), messages.names(run, Integer.MAX_VALUE), Messages.value("run", run.number),
				Messages.value("label", label), Messages.value("seed", Bukkit.getWorlds().getFirst().getSeed())));
		new Countdown(messages, run, label, settings.countdown(), this::finish).runTaskTimer(this, 0, SECOND);
	}

	private void finish() {
		settle(() -> await(new RunEndEvent(snapshot()), () -> settle(this::disconnect)));
	}

	/** Someone may have died in this very tick; that death is complete only in the next one. */
	private void settle(Runnable then) {
		if (handled < run.deaths().size()) {
			Bukkit.getScheduler().runTask(this, () -> settle(then));
		} else {
			then.run();
		}
	}

	private void disconnect() {
		Component message = messages.get("kick", messages.reason(run), messages.names(run, 10), Messages.value("run", run.number), Messages.value("label", label));
		List.copyOf(Bukkit.getOnlinePlayers()).forEach(p -> p.kick(message));
		request();
	}

	/** Repeated until it works: everyone has been disconnected, so nothing else would end the run. */
	private void request() {
		if (settings.after() == Settings.AfterReset.EXTERNAL) {
			WorldResetEvent event = new WorldResetEvent(snapshot());
			event.callEvent();
			if (!event.isAccepted()) {
				getLogger().severe("after-reset is external, but no plugin has taken over the reset; trying again in 10 s");
				Bukkit.getScheduler().runTaskLater(this, this::request, 10 * SECOND);
				return;
			}
			run.markRequested();
			changed();
			getLogger().info("run " + run.number + " is over; another plugin resets the world");
			return;
		}
		try {
			// The bootstrapper moves the world only when this file says that the run is over.
			Store.save(world, run);
			WorldReset.request(getDataFolder().toPath(), world, run, Instant.now(), settings.archives(), settings.keep(), settings.carryOver());
		} catch (IOException e) {
			getLogger().log(Level.SEVERE, "cannot write the reset request; trying again in 10 s", e);
			Bukkit.getScheduler().runTaskLater(this, this::request, 10 * SECOND);
			return;
		}
		run.markRequested();
		changed();
		getLogger().info("run " + run.number + " is over; the world is replaced when the server starts again");
		if (settings.after() == Settings.AfterReset.RESTART) {
			Bukkit.restart();
		} else {
			Bukkit.shutdown();
		}
	}

	/** Refuses everyone, operators and participants included: a player who came back would be cut off by the stop. */
	private final class Refuse implements Listener {
		@EventHandler(priority = EventPriority.HIGHEST)
		void onLogin(AsyncPlayerPreLoginEvent event) {
			if (closing) {
				event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, refusal);
			}
		}
	}

	/** Ends the run, whoever is alive. */
	private void force(String reason) {
		run.force(reason);
		closing = true;
		changed();
		close();
	}

	private final class Api implements HardcoreReset {
		@Override
		public HardcoreRun run() {
			return snapshot();
		}

		@Override
		public boolean reset(String reason) {
			if (closing) {
				return false;
			}
			getLogger().info("another plugin ends run " + run.number);
			force(reason);
			return true;
		}

		@Override
		public void setLabel(String text) {
			label = text == null ? Integer.toString(run.number) : text;
		}
	}

	private final class HardcoreCommand implements BasicCommand {
		@Override
		public void execute(CommandSourceStack source, String[] args) {
			CommandSender sender = source.getSender();
			String line = String.join(" ", args);
			switch (line) {
				case "", "status" -> sender.sendMessage(messages.get("status", Messages.value("run", run.number), Messages.value("label", label),
						Messages.value("id", run.id), Messages.value("joined", run.joinedCount()),
						Messages.value("dead", run.deaths().size()), messages.names(run, 10), messages.yesNo("end", run.endEntered()),
						messages.yesNo("closing", closing), messages.yesNo("requested", run.requested())));
				case "reset", "reset confirm" -> {
					if (!sender.hasPermission(RESET)) {
						sender.sendMessage(messages.get("no-permission"));
					} else if (closing && !(run.requested() && !counting)) {
						sender.sendMessage(messages.get("already-closing"));
					} else if (line.equals("reset")) {
						sender.sendMessage(messages.get("confirm", Messages.value("run", run.number), Messages.value("label", label)));
					} else {
						getLogger().info(sender.getName() + " ends run " + run.number);
						force(null);
					}
				}
				default -> sender.sendMessage(messages.get("usage"));
			}
		}

		@Override
		public Collection<String> suggest(CommandSourceStack source, String[] args) {
			if (args.length > 1) {
				return args.length == 2 && args[0].equals("reset") ? List.of("confirm") : List.of();
			}
			return source.getSender().hasPermission(RESET) ? List.of("status", "reset") : List.of("status");
		}

		@Override
		public String permission() {
			return "hardcoreresetcycle.status";
		}
	}
}
