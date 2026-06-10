package me.maybeizen.ZenTPA.manager;

import me.maybeizen.ZenTPA.config.ConfigManager;
import me.maybeizen.ZenTPA.database.RequestRepository;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ToggleManager {

    private final ConfigManager configManager;
    private final RequestRepository repository;
    private final ConcurrentHashMap<UUID, Boolean> preferences = new ConcurrentHashMap<>();

    public ToggleManager(ConfigManager configManager, RequestRepository repository) {
        this.configManager = configManager;
        this.repository = repository;
    }

    public void loadFromDatabase(Map<UUID, Boolean> storedPreferences) {
        preferences.putAll(storedPreferences);
    }

    public boolean isAccepting(UUID uuid) {
        return preferences.getOrDefault(uuid, configManager.isDefaultAccepting());
    }

    public boolean toggle(UUID uuid) {
        boolean newValue = !isAccepting(uuid);
        preferences.put(uuid, newValue);
        repository.setPreference(uuid, newValue);
        return newValue;
    }
}
