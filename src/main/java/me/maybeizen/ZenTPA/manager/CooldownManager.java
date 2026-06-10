package me.maybeizen.ZenTPA.manager;

import me.maybeizen.ZenTPA.config.ConfigManager;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CooldownManager {

    private final ConfigManager configManager;
    private final ConcurrentHashMap<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public CooldownManager(ConfigManager configManager) {
        this.configManager = configManager;
    }

    public boolean isOnCooldown(UUID uuid) {
        Long expiry = cooldowns.get(uuid);
        if (expiry == null) return false;

        if (System.currentTimeMillis() >= expiry) {
            cooldowns.remove(uuid);
            return false;
        }

        return true;
    }

    public int getRemainingSeconds(UUID uuid) {
        Long expiry = cooldowns.get(uuid);
        if (expiry == null) return 0;

        long remaining = expiry - System.currentTimeMillis();
        if (remaining <= 0) {
            cooldowns.remove(uuid);
            return 0;
        }

        return (int) Math.ceil(remaining / 1000.0);
    }

    public void setCooldown(UUID uuid) {
        int seconds = configManager.getCooldown();
        if (seconds > 0) {
            cooldowns.put(uuid, System.currentTimeMillis() + (seconds * 1000L));
        }
    }

    public void clearAll() {
        cooldowns.clear();
    }
}
