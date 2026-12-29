package com.zenstudios.zentpa.api;

import java.util.Set;
import java.util.UUID;

/** Immutable public view of a player's persisted teleportation preferences. */
public record PlayerPreferencesView(
    UUID playerId,
    boolean acceptingRequests,
    boolean autoAccept,
    boolean notificationsEnabled,
    Set<UUID> ignoredPlayers) {

  public PlayerPreferencesView {
    ignoredPlayers = ignoredPlayers == null ? Set.of() : Set.copyOf(ignoredPlayers);
  }
}
