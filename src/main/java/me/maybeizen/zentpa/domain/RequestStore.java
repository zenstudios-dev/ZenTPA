package me.maybeizen.zentpa.domain;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.UUID;

/** Index mutations and journal submissions are serialized; no platform calls enter this lock. */
public final class RequestStore {
  public enum AddResult {
    ADDED,
    ALREADY_SENT,
    TARGET_BUSY,
    CLOSED
  }

  public record Claim(TpaRequest request, UUID token) {}

  private static final Comparator<TpaRequest> CREATION =
      Comparator.comparingLong(TpaRequest::createdAt).thenComparing(TpaRequest::id);
  private static final Comparator<TpaRequest> EXPIRY =
      Comparator.comparingLong(TpaRequest::expiresAt).thenComparing(TpaRequest::id);
  private final Map<UUID, TpaRequest> outgoing = new HashMap<>();
  private final Map<UUID, NavigableSet<TpaRequest>> incoming = new HashMap<>();
  private final NavigableSet<TpaRequest> deadlines = new TreeSet<>(EXPIRY);
  private final Map<String, Claim> claims = new HashMap<>();

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final RequestJournal journal;

  private final Clock clock;
  private boolean closed;

  public RequestStore(RequestJournal journal, Clock clock) {
    this.journal = journal;
    this.clock = clock;
  }

  public synchronized AddResult add(TpaRequest request, boolean multiple) {
    if (closed) return AddResult.CLOSED;
    if (outgoing.containsKey(request.senderId())) return AddResult.ALREADY_SENT;
    if (!multiple && incoming.containsKey(request.targetId())) return AddResult.TARGET_BUSY;
    index(request);
    journal.insertRequest(request);
    return AddResult.ADDED;
  }

  public synchronized void restore(List<TpaRequest> requests) {
    if (closed) return;
    for (TpaRequest request : requests) {
      if (request.expiresAt() > clock.millis() && !outgoing.containsKey(request.senderId()))
        index(request);
    }
  }

  private void index(TpaRequest request) {
    outgoing.put(request.senderId(), request);
    incoming.computeIfAbsent(request.targetId(), ignored -> new TreeSet<>(CREATION)).add(request);
    deadlines.add(request);
  }

  public synchronized List<TpaRequest> incoming(UUID target) {
    var requests = incoming.get(target);
    return requests == null ? List.of() : List.copyOf(requests);
  }

  public synchronized int incomingCount(UUID target) {
    var requests = incoming.get(target);
    return requests == null ? 0 : requests.size();
  }

  public synchronized TpaRequest outgoing(UUID sender) {
    return outgoing.get(sender);
  }

  public synchronized boolean remove(TpaRequest request) {
    if (closed || !outgoing.remove(request.senderId(), request)) return false;
    var requests = incoming.get(request.targetId());
    requests.remove(request);
    if (requests.isEmpty()) incoming.remove(request.targetId());
    deadlines.remove(request);
    claims.remove(request.id());
    journal.deleteRequest(request.id());
    return true;
  }

  public synchronized Claim claim(TpaRequest request) {
    if (closed
        || request.expiresAt() <= clock.millis()
        || !request.equals(outgoing.get(request.senderId()))
        || claims.containsKey(request.id())) return null;
    Claim claim = new Claim(request, UUID.randomUUID());
    claims.put(request.id(), claim);
    return claim;
  }

  public synchronized boolean finishClaim(Claim claim, boolean consume) {
    if (!claims.remove(claim.request().id(), claim)) return false;
    if (!consume) return true;
    return claim.request().expiresAt() > clock.millis() && remove(claim.request());
  }

  public synchronized List<TpaRequest> expire(int limit) {
    if (limit < 1) throw new IllegalArgumentException("Expiry limit must be positive");
    List<TpaRequest> expired = new ArrayList<>();
    while (!deadlines.isEmpty()
        && expired.size() < limit
        && deadlines.first().expiresAt() <= clock.millis()) {
      TpaRequest request = deadlines.first();
      remove(request);
      expired.add(request);
    }
    return List.copyOf(expired);
  }

  public synchronized List<TpaRequest> removePlayer(UUID player) {
    var affected = new ArrayList<>(incoming(player));
    TpaRequest sent = outgoing.get(player);
    if (sent != null && !affected.contains(sent)) affected.add(sent);
    affected.forEach(this::remove);
    return List.copyOf(affected);
  }

  public synchronized void close() {
    closed = true;
    outgoing.clear();
    incoming.clear();
    deadlines.clear();
    claims.clear();
  }
}
