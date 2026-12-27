package io.github.jukey17.hardcoreresetcycle;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/** The texts of lang/&lt;language&gt;.yml. A text that is missing there comes from the English file in the jar. */
final class Messages {
	private final YamlConfiguration texts = new YamlConfiguration();

	Messages(JavaPlugin plugin, String language) throws IOException, InvalidConfigurationException {
		Path directory = plugin.getDataFolder().toPath().resolve("lang");
		for (String bundled : List.of("en", "ja")) {
			if (!Files.exists(directory.resolve(bundled + ".yml"))) {
				plugin.saveResource("lang/" + bundled + ".yml", false);
			}
		}
		texts.loadFromString(Files.readString(directory.resolve(language + ".yml")));
		try (InputStreamReader in = new InputStreamReader(plugin.getResource("lang/en.yml"), StandardCharsets.UTF_8)) {
			texts.setDefaults(YamlConfiguration.loadConfiguration(in));
		}
	}

	Component get(String key, TagResolver... values) {
		return MiniMessage.miniMessage().deserialize(texts.getString(key, key), values);
	}

	static TagResolver value(String key, Object value) {
		return Placeholder.unparsed(key, String.valueOf(value));
	}

	/** The names of the dead in order, shortened after the limit. */
	TagResolver names(Run run, int limit) {
		List<Run.Death> deaths = run.deaths();
		if (deaths.isEmpty()) {
			return Placeholder.component("names", get("names-none"));
		}
		String names = String.join(texts.getString("names-separator", ", "), deaths.stream().limit(limit).map(Run.Death::name).toList());
		return deaths.size() <= limit ? value("names", names)
				: Placeholder.component("names", get("names-more", value("names", names), value("count", deaths.size() - limit)));
	}

	TagResolver reason(Run run) {
		return Placeholder.component("reason", run.forcedReason() != null ? Component.text(run.forcedReason()) : get(run.decided().message));
	}

	TagResolver yesNo(String key, boolean value) {
		return Placeholder.component(key, get(value ? "yes" : "no"));
	}
}
