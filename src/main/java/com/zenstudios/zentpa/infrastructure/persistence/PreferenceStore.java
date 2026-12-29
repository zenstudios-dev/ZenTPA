package com.zenstudios.zentpa.infrastructure.persistence;

import com.zenstudios.zentpa.domain.PlayerPreferences;
import java.util.Map;
import java.util.UUID;

/** Persistence port for durable player teleportation preferences and ignore lists. */
public interface PreferenceStore extends AutoCloseable {

  /** Loads all persisted player preferences on startup. */
  Map<UUID, PlayerPreferences> loadAll();

  /** Persists updated player preferences asynchronously. */
  void save(PlayerPreferences preferences);

  @Override
  void close();
}
