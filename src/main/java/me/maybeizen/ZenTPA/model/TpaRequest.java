package me.maybeizen.ZenTPA.model;

import java.util.UUID;

public record TpaRequest(
        String id,
        UUID senderId,
        String senderName,
        UUID targetId,
        String targetName,
        RequestType type,
        long createdAt,
        long expiresAt
) {}
