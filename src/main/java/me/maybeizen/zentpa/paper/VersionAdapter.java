package me.maybeizen.zentpa.paper;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.Player;

public final class VersionAdapter {
  private static String serverVersion;
  private static Map<String, String> legacySounds = Map.of();
  private static final Set<String> warnedSounds = ConcurrentHashMap.newKeySet();

  private VersionAdapter() {}

  public static void init() {
    serverVersion = Bukkit.getMinecraftVersion();
    Map<String, String> sounds = new HashMap<>();
    // Use Keyed rather than Sound enum methods; Sound changed from an enum to an interface.
    for (Keyed sound : Registry.SOUNDS) {
      var key = sound.getKey();
      sounds.put(key.getKey().replace('.', '_').toUpperCase(Locale.ROOT), key.toString());
    }
    legacySounds = Map.copyOf(sounds);
    warnedSounds.clear();
    Bukkit.getLogger().info("[ZenTPA] Detected server version: " + serverVersion);
  }

  public static void playSound(Player player, String name) {
    playSound(player, name, 1, 1);
  }

  public static void playSound(Player player, String name, float volume, float pitch) {
    if (name == null || name.isBlank()) return;
    String sound = legacySounds.get(name.toUpperCase(Locale.ROOT));
    if (sound == null) {
      String normalized = name.toLowerCase(Locale.ROOT);
      if (!normalized.contains(":")) normalized = "minecraft:" + normalized;
      if (NamespacedKey.fromString(normalized) != null
          && (name.contains(":") || name.contains("."))) sound = normalized;
    }
    if (sound == null) {
      if (warnedSounds.add(name))
        Bukkit.getLogger().warning("[ZenTPA] Unknown sound in config: '" + name + "'.");
      return;
    }
    player.playSound(player.getLocation(), sound, volume, pitch);
  }

  public static String getServerVersion() {
    return serverVersion;
  }
}
