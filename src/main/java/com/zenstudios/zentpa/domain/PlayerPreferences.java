package com.zenstudios.zentpa.domain;

import com.zenstudios.zentpa.api.PlayerPreferencesView;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Immutable domain snapshot of a player's teleportation preferences. */
public record PlayerPreferences(
    UUID playerId,
    boolean acceptingRequests,
    boolean autoAccept,
    boolean notificationsEnabled,
    Set<UUID> ignoredPlayers) {

  public PlayerPreferences {
    ignoredPlayers = ignoredPlayers == null ? Set.of() : Set.copyOf(ignoredPlayers);
  }

  public static PlayerPreferences defaults(UUID playerId, boolean defaultAccepting) {
    return new PlayerPreferences(playerId, defaultAccepting, false, true, Set.of());
  }

  public boolean isIgnoring(UUID otherPlayer) {
    return ignoredPlayers.contains(otherPlayer);
  }

  public PlayerPreferences withAccepting(boolean value) {
    return new PlayerPreferences(playerId, value, autoAccept, notificationsEnabled, ignoredPlayers);
  }

  public PlayerPreferences withAutoAccept(boolean value) {
    return new PlayerPreferences(
        playerId, acceptingRequests, value, notificationsEnabled, ignoredPlayers);
  }

  public PlayerPreferences withIgnored(UUID target) {
    Set<UUID> next = new HashSet<>(ignoredPlayers);
    next.add(target);
    return new PlayerPreferences(
        playerId, acceptingRequests, autoAccept, notificationsEnabled, next);
  }

  public PlayerPreferences withoutIgnored(UUID target) {
    Set<UUID> next = new HashSet<>(ignoredPlayers);
    next.remove(target);
    return new PlayerPreferences(
        playerId, acceptingRequests, autoAccept, notificationsEnabled, next);
  }

  public PlayerPreferencesView toView() {
    return new PlayerPreferencesView(
        playerId, acceptingRequests, autoAccept, notificationsEnabled, ignoredPlayers);
  }
}
