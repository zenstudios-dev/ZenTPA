package com.zenstudios.zentpa.application;

import com.zenstudios.zentpa.config.ZenTpaConfig;
import com.zenstudios.zentpa.domain.PlayerPreferences;
import com.zenstudios.zentpa.infrastructure.persistence.PreferenceStore;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Manages durable per-player teleportation preferences and ignore lists. */
public final class PreferenceService {

  private final Supplier<ZenTpaConfig> configSupplier;
  private final PreferenceStore store;
  private final ConcurrentHashMap<UUID, PlayerPreferences> cache = new ConcurrentHashMap<>();

  public PreferenceService(Supplier<ZenTpaConfig> configSupplier, PreferenceStore store) {
    this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier");
    this.store = Objects.requireNonNull(store, "store");
  }

  public void loadAll() {
    Map<UUID, PlayerPreferences> loaded = store.loadAll();
    cache.clear();
    cache.putAll(loaded);
  }

  public PlayerPreferences get(UUID playerId) {
    Objects.requireNonNull(playerId, "playerId");
    return cache.computeIfAbsent(
        playerId, id -> PlayerPreferences.defaults(id, configSupplier.get().defaultAccepting()));
  }

  public boolean toggleAccepting(UUID playerId) {
    PlayerPreferences updated =
        cache.compute(
            playerId,
            (id, existing) -> {
              PlayerPreferences base =
                  existing != null
                      ? existing
                      : PlayerPreferences.defaults(id, configSupplier.get().defaultAccepting());
              return base.withAccepting(!base.acceptingRequests());
            });
    store.save(updated);
    return updated.acceptingRequests();
  }

  public boolean toggleAutoAccept(UUID playerId) {
    PlayerPreferences updated =
        cache.compute(
            playerId,
            (id, existing) -> {
              PlayerPreferences base =
                  existing != null
                      ? existing
                      : PlayerPreferences.defaults(id, configSupplier.get().defaultAccepting());
              return base.withAutoAccept(!base.autoAccept());
            });
    store.save(updated);
    return updated.autoAccept();
  }

  public boolean ignore(UUID ownerId, UUID ignoredId) {
    PlayerPreferences before = get(ownerId);
    if (before.isIgnoring(ignoredId)) {
      return false;
    }
    PlayerPreferences updated = cache.compute(ownerId, (id, ex) -> get(id).withIgnored(ignoredId));
    store.save(updated);
    return true;
  }

  public boolean unignore(UUID ownerId, UUID ignoredId) {
    PlayerPreferences before = get(ownerId);
    if (!before.isIgnoring(ignoredId)) {
      return false;
    }
    PlayerPreferences updated =
        cache.compute(ownerId, (id, ex) -> get(id).withoutIgnored(ignoredId));
    store.save(updated);
    return true;
  }
}
