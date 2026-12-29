package me.maybeizen.zentpa.application.port;

import java.util.Map;
import java.util.UUID;

public interface Presentation {
  enum TitleKind {
    TELEPORTING,
    SUCCESS,
    CANCELLED
  }

  void message(UUID player, String key, Map<String, String> values);

  default void message(UUID player, String key) {
    message(player, key, Map.of());
  }

  void raw(UUID player, String key, Map<String, String> values);

  void sound(UUID player, String key);

  void title(UUID player, TitleKind kind);
}
