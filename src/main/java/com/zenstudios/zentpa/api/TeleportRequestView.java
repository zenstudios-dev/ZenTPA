package com.zenstudios.zentpa.api;

import java.util.Objects;
import java.util.UUID;

/** Immutable public snapshot of a teleportation request. */
public record TeleportRequestView(
    String id,
    UUID senderId,
    String senderName,
    UUID targetId,
    String targetName,
    RequestDirection direction,
    RequestStatus status,
    long createdAtMillis,
    long expiresAtMillis) {

  public TeleportRequestView {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(senderId, "senderId");
    Objects.requireNonNull(senderName, "senderName");
    Objects.requireNonNull(targetId, "targetId");
    Objects.requireNonNull(targetName, "targetName");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(status, "status");
  }

  /** Returns the UUID of the player who will actually teleport. */
  public UUID teleporterId() {
    return direction == RequestDirection.TO_TARGET ? senderId : targetId;
  }

  /** Returns the UUID of the player whose location is the destination. */
  public UUID destinationOwnerId() {
    return direction == RequestDirection.TO_TARGET ? targetId : senderId;
  }
}
