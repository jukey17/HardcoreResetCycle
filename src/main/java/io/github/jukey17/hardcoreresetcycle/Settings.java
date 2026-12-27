package io.github.jukey17.hardcoreresetcycle;

import java.nio.file.Path;
import java.util.List;
import org.bukkit.configuration.file.FileConfiguration;

/** config.yml. An invalid value throws IllegalArgumentException, so that a typing error never changes the rules. */
record Settings(String language, Rule rule, int countdown, AfterReset after, Path archives, int keep, List<String> carryOver, List<String> commands) {
	/** How the world is replaced once the countdown is over. */
	enum AfterReset {
		STOP, RESTART, EXTERNAL
	}

	static Settings of(FileConfiguration config) {
		String language = config.getString("language", "en");
		if (!language.matches("[A-Za-z0-9_-]{1,32}")) {
			throw new IllegalArgumentException("invalid language: " + language);
		}
		String after = config.getString("after-reset", "stop");
		AfterReset afterReset = switch (after) {
			case "stop" -> AfterReset.STOP;
			case "restart" -> AfterReset.RESTART;
			case "external" -> AfterReset.EXTERNAL;
			default -> throw new IllegalArgumentException("invalid after-reset: " + after);
		};
		String archives = config.getString("archive.directory", "");
		if (archives.isBlank()) {
			throw new IllegalArgumentException("archive.directory is empty");
		}
		return new Settings(language, Rule.of(config.getString("rule")), number(config, "countdown-seconds", 0, 300), afterReset,
				Path.of(archives), number(config, "archive.keep", -1, Integer.MAX_VALUE),
				config.getStringList("carry-over").stream().map(WorldReset::carryOver).toList(), List.copyOf(config.getStringList("new-world-commands")));
	}

	private static int number(FileConfiguration config, String key, int min, int max) {
		if (!config.isInt(key) || config.getInt(key) < min || config.getInt(key) > max) {
			throw new IllegalArgumentException("invalid " + key + ": " + config.get(key));
		}
		return config.getInt(key);
	}
}
