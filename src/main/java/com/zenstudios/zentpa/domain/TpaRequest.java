package com.zenstudios.zentpa.domain;

import com.zenstudios.zentpa.api.RequestDirection;
import com.zenstudios.zentpa.api.RequestStatus;
import com.zenstudios.zentpa.api.TeleportRequestView;
import java.util.Objects;
import java.util.UUID;

/** Immutable domain entity representing a player-to-player teleportation request. */
public record TpaRequest(
    String id,
    UUID senderId,
    String senderName,
    UUID targetId,
    String targetName,
    RequestDirection direction,
    long createdAtMillis,
    long expiresAtMillis) {

  public TpaRequest {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(senderId, "senderId");
    Objects.requireNonNull(senderName, "senderName");
    Objects.requireNonNull(targetId, "targetId");
    Objects.requireNonNull(targetName, "targetName");
    Objects.requireNonNull(direction, "direction");
  }

  public UUID teleporterId() {
    return direction == RequestDirection.TO_TARGET ? senderId : targetId;
  }

  public UUID destinationOwnerId() {
    return direction == RequestDirection.TO_TARGET ? targetId : senderId;
  }

  public TeleportRequestView toView(RequestStatus status) {
    return new TeleportRequestView(
        id,
        senderId,
        senderName,
        targetId,
        targetName,
        direction,
        status,
        createdAtMillis,
        expiresAtMillis);
  }
}
