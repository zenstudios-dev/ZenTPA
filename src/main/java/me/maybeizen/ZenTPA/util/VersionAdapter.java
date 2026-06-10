package me.maybeizen.ZenTPA.util;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.logging.Level;

public class VersionAdapter {

    private static String serverVersion;

    public static void init() {
        serverVersion = Bukkit.getMinecraftVersion();
        Bukkit.getLogger().info("[ZenTPA] Detected server version: " + serverVersion);
    }

    public static void playSound(Player player, String soundName) {
        if (soundName == null || soundName.isBlank()) return;
        playSound(player, soundName.toUpperCase(), 1.0f, 1.0f);
    }

    public static void playSound(Player player, String soundName, float volume, float pitch) {
        if (soundName == null || soundName.isBlank()) return;
        try {
            Sound sound = Sound.valueOf(soundName.toUpperCase());
            player.playSound(player.getLocation(), sound, volume, pitch);
        } catch (IllegalArgumentException e) {
            Bukkit.getLogger().log(Level.WARNING,
                    "[ZenTPA] Unknown sound in config: '" + soundName + "'. Check your sounds section.");
        }
    }

    public static String getServerVersion() {
        return serverVersion;
    }
}
