package com.zenstudios.zentpa.domain;

import com.zenstudios.zenlib.api.teleport.TeleportState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Lease-based state machine tracking active teleportation operations per player so concurrent
 * accepts, movement cancellations, damage cancellations, and late async callbacks never overlap.
 */
public final class OperationRegistry {

  public record Lease(UUID playerId, long token) {}

  private static final class Entry {
    final Lease lease;
    TeleportState state;

    Entry(Lease lease, TeleportState state) {
      this.lease = lease;
      this.state = state;
    }
  }

  private final Map<UUID, Entry> active = new HashMap<>();
  private long sequence;
  private boolean closed;

  public synchronized Optional<Lease> reserve(UUID playerId) {
    Objects.requireNonNull(playerId, "playerId");
    if (closed || active.containsKey(playerId)) {
      return Optional.empty();
    }
    Lease lease = new Lease(playerId, ++sequence);
    active.put(playerId, new Entry(lease, TeleportState.PREPARING));
    return Optional.of(lease);
  }

  public synchronized boolean isActive(Lease lease) {
    Entry entry = active.get(lease.playerId());
    return !closed && entry != null && entry.lease.token() == lease.token();
  }

  public synchronized Optional<Lease> findLease(UUID playerId) {
    Entry entry = active.get(playerId);
    return entry == null ? Optional.empty() : Optional.of(entry.lease);
  }

  public synchronized Optional<TeleportState> state(UUID playerId) {
    Entry entry = active.get(playerId);
    return entry == null ? Optional.empty() : Optional.of(entry.state);
  }

  public synchronized boolean transition(Lease lease, TeleportState expected, TeleportState next) {
    Entry entry = active.get(lease.playerId());
    if (entry == null || entry.lease.token() != lease.token() || entry.state != expected) {
      return false;
    }
    entry.state = next;
    return true;
  }

  public synchronized boolean finish(Lease lease) {
    Entry entry = active.get(lease.playerId());
    if (entry == null || entry.lease.token() != lease.token()) {
      return false;
    }
    active.remove(lease.playerId());
    return true;
  }

  public synchronized int activeCount() {
    return active.size();
  }

  public synchronized List<Lease> closeAll() {
    closed = true;
    List<Lease> leases = new ArrayList<>(active.size());
    for (Entry entry : active.values()) {
      leases.add(entry.lease);
    }
    active.clear();
    return leases;
  }
}
