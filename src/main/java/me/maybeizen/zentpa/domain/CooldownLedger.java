package me.maybeizen.zentpa.domain;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CooldownLedger {
  private final Clock clock;
  private final ConcurrentHashMap<UUID, Long> deadlines = new ConcurrentHashMap<>();

  public CooldownLedger(Clock clock) {
    this.clock = clock;
  }

  public void start(UUID player, int seconds) {
    if (seconds > 0) deadlines.put(player, clock.millis() + seconds * 1000L);
  }

  public int remaining(UUID player) {
    Long deadline = deadlines.get(player);
    if (deadline == null) return 0;
    long remaining = deadline - clock.millis();
    if (remaining <= 0) {
      deadlines.remove(player, deadline);
      return 0;
    }
    return (int) Math.min(Integer.MAX_VALUE, (remaining + 999) / 1000);
  }

  public void remove(UUID player) {
    deadlines.remove(player);
  }
}
