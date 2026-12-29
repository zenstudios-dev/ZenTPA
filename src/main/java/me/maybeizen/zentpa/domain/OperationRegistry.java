package me.maybeizen.zentpa.domain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Identity-checked state machine; independent of tasks, players, and server threads. */
public final class OperationRegistry {
  public enum Phase {
    RESERVED,
    WARMING,
    TELEPORTING,
    COMPLETING
  }

  public record Lease(UUID player, UUID token) {}

  private record Entry(Lease lease, Phase phase) {}

  private final Map<UUID, Entry> entries = new HashMap<>();
  private boolean closed;

  public synchronized Lease reserve(UUID player) {
    if (closed || entries.containsKey(player)) return null;
    Lease lease = new Lease(player, UUID.randomUUID());
    entries.put(player, new Entry(lease, Phase.RESERVED));
    return lease;
  }

  public synchronized boolean active(Lease lease) {
    Entry entry = entries.get(lease.player());
    return entry != null && entry.lease().equals(lease);
  }

  public synchronized Phase phase(UUID player) {
    Entry entry = entries.get(player);
    return entry == null ? null : entry.phase();
  }

  public synchronized boolean transition(Lease lease, Phase expected, Phase next) {
    if (!active(lease) || entries.get(lease.player()).phase() != expected) return false;
    boolean allowed =
        expected == Phase.RESERVED && (next == Phase.WARMING || next == Phase.TELEPORTING)
            || expected == Phase.WARMING && next == Phase.TELEPORTING
            || expected == Phase.TELEPORTING && next == Phase.COMPLETING;
    if (!allowed)
      throw new IllegalArgumentException(
          "Invalid operation transition: " + expected + " -> " + next);
    entries.put(lease.player(), new Entry(lease, next));
    return true;
  }

  public synchronized boolean finish(Lease lease) {
    if (!active(lease)) return false;
    entries.remove(lease.player());
    return true;
  }

  public synchronized Lease lease(UUID player) {
    Entry entry = entries.get(player);
    return entry == null ? null : entry.lease();
  }

  public synchronized List<Lease> close() {
    closed = true;
    List<Lease> leases = entries.values().stream().map(Entry::lease).toList();
    entries.clear();
    return leases;
  }
}
