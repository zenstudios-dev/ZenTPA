package me.maybeizen.zentpa.paper;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import me.maybeizen.zentpa.application.Settings;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

/** Publishes settings and message templates together only after both files validate. */
public final class Configuration {
  public record Snapshot(
      Settings settings,
      Map<String, String> messages,
      Map<String, Component> components,
      Component prefix) {
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "EI_EXPOSE_REP2",
        justification = "Adventure Component is immutable; maps are defensively copied.")
    public Snapshot {
      messages = Map.copyOf(messages);
      components = Map.copyOf(components);
    }

    @Override
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "EI_EXPOSE_REP",
        justification = "Adventure Component is immutable.")
    public Component prefix() {
      return prefix;
    }
  }

  private final Path directory;
  private volatile Snapshot snapshot;

  public Configuration(Path directory) {
    this.directory = directory;
    reload();
  }

  public Settings settings() {
    return snapshot.settings();
  }

  public Snapshot snapshot() {
    return snapshot;
  }

  public void reload() {
    try {
      FileConfiguration config = load("config.yml");
      FileConfiguration messages = load("messages.yml");
      validate(config);
      Settings settings = parse(config);
      Map<String, String> raw = new HashMap<>();
      Map<String, Component> components = new HashMap<>();
      for (String key : messages.getKeys(false)) {
        if (!(messages.get(key) instanceof String value))
          throw new IllegalArgumentException("Message must be a string: " + key);
        raw.put(key, value);
        if (!value.contains("%")) components.put(key, MessageUtil.parse(value));
      }
      Component prefix = MessageUtil.parse(raw.getOrDefault("prefix", ""));
      snapshot = new Snapshot(settings, raw, components, prefix);
    } catch (IOException | org.bukkit.configuration.InvalidConfigurationException e) {
      throw new IllegalArgumentException("Could not load ZenTPA configuration", e);
    }
  }

  private FileConfiguration load(String name)
      throws IOException, org.bukkit.configuration.InvalidConfigurationException {
    YamlConfiguration defaults = new YamlConfiguration();
    try (InputStream stream =
            Objects.requireNonNull(Configuration.class.getClassLoader().getResourceAsStream(name));
        Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
      defaults.load(reader);
    }
    YamlConfiguration result = new YamlConfiguration();
    result.load(directory.resolve(name).toFile());
    result.setDefaults(defaults);
    result.options().copyDefaults(true);
    return result;
  }

  private void validate(FileConfiguration config) {
    for (String key :
        List.of(
            "request-timeout",
            "cooldown",
            "warmup-seconds",
            "hunger-cost",
            "xp-cost",
            "blindness-duration",
            "nausea-duration",
            "invulnerability-seconds",
            "fire-resistance-seconds",
            "title-fade-in",
            "title-stay",
            "title-fade-out")) {
      if (!(config.get(key) instanceof Number number)
          || !Double.isFinite(number.doubleValue())
          || number.doubleValue() != number.intValue())
        throw new IllegalArgumentException("Expected an integer: " + key);
    }
    if (!(config.get("currency-cost") instanceof Number number)
        || !Double.isFinite(number.doubleValue()))
      throw new IllegalArgumentException("Expected a finite currency-cost");
    for (String key :
        List.of(
            "default-accepting",
            "allow-multiple-incoming",
            "cancel-on-move",
            "require-costs",
            "enable-titles",
            "enable-sounds",
            "debug")) {
      if (!(config.get(key) instanceof Boolean))
        throw new IllegalArgumentException("Expected a boolean: " + key);
    }
  }

  private Settings parse(FileConfiguration config) {
    return new Settings(
        Math.max(1, config.getInt("request-timeout", 60)),
        Math.max(0, config.getInt("cooldown", 10)),
        config.getBoolean("default-accepting", true),
        config.getBoolean("allow-multiple-incoming", true),
        Math.max(0, config.getInt("warmup-seconds", 3)),
        config.getBoolean("cancel-on-move", true),
        Math.max(0, config.getInt("hunger-cost", 0)),
        Math.max(0, config.getInt("xp-cost", 0)),
        nonNegative(config.getDouble("currency-cost", 0)),
        config.getBoolean("require-costs", false),
        Math.max(0, config.getInt("blindness-duration", 0)),
        Math.max(0, config.getInt("nausea-duration", 0)),
        Math.max(0, config.getInt("invulnerability-seconds", 2)),
        Math.max(0, config.getInt("fire-resistance-seconds", 0)),
        config.getBoolean("enable-titles", true),
        Math.max(0, config.getInt("title-fade-in", 10)),
        Math.max(0, config.getInt("title-stay", 40)),
        Math.max(0, config.getInt("title-fade-out", 10)),
        config.getBoolean("enable-sounds", true),
        Map.copyOf(loadSounds(config)),
        config.getBoolean("debug", false));
  }

  private static double nonNegative(double value) {
    return Double.isFinite(value) ? Math.max(0, value) : 0;
  }

  private Map<String, String> loadSounds(FileConfiguration config) {
    Map<String, String> result = new HashMap<>();
    ConfigurationSection section = config.getConfigurationSection("sounds");
    if (section != null) {
      for (String key : section.getKeys(false)) {
        result.put(key, section.getString(key, ""));
      }
    }
    result.putIfAbsent("request-sent", "BLOCK_NOTE_BLOCK_HAT");
    result.putIfAbsent("request-received", "BLOCK_NOTE_BLOCK_PLING");
    result.putIfAbsent("accepted", "ENTITY_PLAYER_LEVELUP");
    result.putIfAbsent("denied", "BLOCK_NOTE_BLOCK_BASS");
    result.putIfAbsent("cancelled", "BLOCK_NOTE_BLOCK_BASS");
    result.putIfAbsent("teleport", "ENTITY_ENDERMAN_TELEPORT");
    return result;
  }
}
