package me.maybeizen.zentpa.application.port;

import java.util.UUID;
import java.util.concurrent.CompletionStage;

public interface PlayerGateway {
  record PlayerRef(UUID id, String name) {}

  record Destination(UUID world, double x, double y, double z, float yaw, float pitch) {}

  PlayerRef find(UUID player);

  Destination location(UUID player);

  CompletionStage<Boolean> teleport(UUID player, Destination destination);

  boolean permission(UUID player, String permission);

  int hunger(UUID player);

  int levels(UUID player);

  void hunger(UUID player, int value);

  void levels(UUID player, int value);

  void arrivalEffects(UUID player, me.maybeizen.zentpa.application.Settings settings);
}
