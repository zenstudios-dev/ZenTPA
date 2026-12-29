package com.zenstudios.zentpa.domain;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Thread-safe, indexed in-memory store for active teleportation requests.
 *
 * <p>Provides O(1) lookups by ID, sender, and recipient, enforces duplicate prevention and
 * configurable incoming/outgoing limits, guarantees atomic single-winner acceptance claims, and
 * supports bounded O(log n) expiry sweeps.
 */
public final class RequestStore {

  public enum AddResult {
    ADDED,
    DUPLICATE_PAIR,
    OUTGOING_LIMIT_REACHED,
    INCOMING_LIMIT_REACHED,
    CLOSED
  }

  public record Claim(TpaRequest request, long token) {}

  private static final Comparator<TpaRequest> BY_EXPIRY =
      Comparator.comparingLong(TpaRequest::expiresAtMillis).thenComparing(TpaRequest::id);

  private final Clock clock;
  private final Map<String, TpaRequest> byId = new HashMap<>();
  private final Map<UUID, LinkedHashMap<String, TpaRequest>> bySender = new HashMap<>();
  private final Map<UUID, LinkedHashMap<String, TpaRequest>> byTarget = new HashMap<>();
  private final NavigableSet<TpaRequest> expiryIndex = new TreeSet<>(BY_EXPIRY);
  private final Map<String, Long> activeClaims = new HashMap<>();
  private long claimSequence;
  private boolean closed;

  public RequestStore(Clock clock) {
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  public synchronized AddResult add(
      TpaRequest request, int maxOutgoing, int maxIncoming, boolean bypassLimits) {
    Objects.requireNonNull(request, "request");
    if (closed) {
      return AddResult.CLOSED;
    }
    LinkedHashMap<String, TpaRequest> senderMap = bySender.get(request.senderId());
    if (senderMap != null) {
      for (TpaRequest existing : senderMap.values()) {
        if (existing.targetId().equals(request.targetId())) {
          return AddResult.DUPLICATE_PAIR;
        }
      }
      if (!bypassLimits && maxOutgoing > 0 && senderMap.size() >= maxOutgoing) {
        return AddResult.OUTGOING_LIMIT_REACHED;
      }
    }
    LinkedHashMap<String, TpaRequest> targetMap = byTarget.get(request.targetId());
    if (!bypassLimits && maxIncoming > 0 && targetMap != null && targetMap.size() >= maxIncoming) {
      return AddResult.INCOMING_LIMIT_REACHED;
    }

    byId.put(request.id(), request);
    bySender
        .computeIfAbsent(request.senderId(), ignored -> new LinkedHashMap<>())
        .put(request.id(), request);
    byTarget
        .computeIfAbsent(request.targetId(), ignored -> new LinkedHashMap<>())
        .put(request.id(), request);
    expiryIndex.add(request);
    return AddResult.ADDED;
  }

  public synchronized Optional<TpaRequest> findById(String id) {
    return Optional.ofNullable(byId.get(id));
  }

  public synchronized List<TpaRequest> incoming(UUID targetId) {
    LinkedHashMap<String, TpaRequest> map = byTarget.get(targetId);
    return map == null ? List.of() : List.copyOf(map.values());
  }

  public synchronized List<TpaRequest> outgoing(UUID senderId) {
    LinkedHashMap<String, TpaRequest> map = bySender.get(senderId);
    return map == null ? List.of() : List.copyOf(map.values());
  }

  public synchronized int incomingCount(UUID targetId) {
    LinkedHashMap<String, TpaRequest> map = byTarget.get(targetId);
    return map == null ? 0 : map.size();
  }

  public synchronized int outgoingCount(UUID senderId) {
    LinkedHashMap<String, TpaRequest> map = bySender.get(senderId);
    return map == null ? 0 : map.size();
  }

  public synchronized int totalPending() {
    return byId.size();
  }

  /** Atomically claims a pending request so concurrent accepts cannot double-execute it. */
  public synchronized Optional<Claim> claim(String requestId) {
    TpaRequest request = byId.get(requestId);
    if (closed || request == null || activeClaims.containsKey(requestId)) {
      return Optional.empty();
    }
    if (request.expiresAtMillis() <= clock.millis()) {
      return Optional.empty();
    }
    long token = ++claimSequence;
    activeClaims.put(requestId, token);
    return Optional.of(new Claim(request, token));
  }

  /** Completes or releases an active claim. Returns {@code true} only for the winning claim. */
  public synchronized boolean finishClaim(Claim claim, boolean consume) {
    Long active = activeClaims.get(claim.request().id());
    if (active == null || active != claim.token()) {
      return false;
    }
    activeClaims.remove(claim.request().id());
    if (consume) {
      return removeInternal(claim.request().id());
    }
    return true;
  }

  public synchronized boolean remove(String requestId) {
    if (activeClaims.containsKey(requestId)) {
      return false;
    }
    return removeInternal(requestId);
  }

  /** Removes and returns all pending requests involving {@code playerId} (e.g., on disconnect). */
  public synchronized List<TpaRequest> removeAllForPlayer(UUID playerId) {
    Set<String> ids = new HashSet<>();
    LinkedHashMap<String, TpaRequest> sent = bySender.get(playerId);
    if (sent != null) {
      ids.addAll(sent.keySet());
    }
    LinkedHashMap<String, TpaRequest> recv = byTarget.get(playerId);
    if (recv != null) {
      ids.addAll(recv.keySet());
    }
    List<TpaRequest> removed = new ArrayList<>(ids.size());
    for (String id : ids) {
      TpaRequest req = byId.get(id);
      if (req != null && removeInternal(id)) {
        activeClaims.remove(id);
        removed.add(req);
      }
    }
    return removed;
  }

  /** Expires up to {@code maxBatch} due unclaimed requests in deadline order. */
  public synchronized List<TpaRequest> expireDue(int maxBatch) {
    long now = clock.millis();
    List<TpaRequest> expired = new ArrayList<>();
    var it = expiryIndex.iterator();
    while (it.hasNext() && expired.size() < maxBatch) {
      TpaRequest candidate = it.next();
      if (candidate.expiresAtMillis() > now) {
        break;
      }
      if (activeClaims.containsKey(candidate.id())) {
        continue;
      }
      it.remove();
      byId.remove(candidate.id());
      removeFromPlayerIndex(bySender, candidate.senderId(), candidate.id());
      removeFromPlayerIndex(byTarget, candidate.targetId(), candidate.id());
      expired.add(candidate);
    }
    return expired;
  }

  public synchronized void close() {
    closed = true;
    byId.clear();
    bySender.clear();
    byTarget.clear();
    expiryIndex.clear();
    activeClaims.clear();
  }

  private boolean removeInternal(String id) {
    TpaRequest existing = byId.remove(id);
    if (existing == null) {
      return false;
    }
    expiryIndex.remove(existing);
    removeFromPlayerIndex(bySender, existing.senderId(), id);
    removeFromPlayerIndex(byTarget, existing.targetId(), id);
    return true;
  }

  private static void removeFromPlayerIndex(
      Map<UUID, LinkedHashMap<String, TpaRequest>> index, UUID playerId, String requestId) {
    LinkedHashMap<String, TpaRequest> map = index.get(playerId);
    if (map != null) {
      map.remove(requestId);
      if (map.isEmpty()) {
        index.remove(playerId);
      }
    }
  }
}
