package com.zenstudios.zentpa.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public developer API for ZenTPA, registered in Paper's {@link org.bukkit.plugin.ServicesManager}.
 *
 * <p><strong>Thread safety:</strong> Read operations ({@link #findIncoming}, {@link #findOutgoing},
 * {@link #getPreferences}) are thread-safe and return immutable views. Mutating operations safely
 * coordinate scheduling onto owning player/entity threads.
 */
public interface ZenTpaApi {

  /** Creates a teleportation request between two online players. */
  Optional<TeleportRequestView> createRequest(
      UUID senderId, UUID targetId, RequestDirection direction);

  /** Returns an unmodifiable snapshot of pending incoming requests for {@code targetId}. */
  List<TeleportRequestView> findIncoming(UUID targetId);

  /** Returns an unmodifiable snapshot of pending outgoing requests sent by {@code senderId}. */
  List<TeleportRequestView> findOutgoing(UUID senderId);

  /** Accepts a pending request addressed to {@code targetId} by unique request {@code id}. */
  boolean acceptRequest(UUID targetId, String requestId);

  /** Denies a pending request addressed to {@code targetId} by unique request {@code id}. */
  boolean denyRequest(UUID targetId, String requestId);

  /** Cancels an outgoing request sent by {@code senderId} by unique request {@code id}. */
  boolean cancelRequest(UUID senderId, String requestId);

  /** Returns the player's current teleportation preferences. */
  PlayerPreferencesView getPreferences(UUID playerId);
}
