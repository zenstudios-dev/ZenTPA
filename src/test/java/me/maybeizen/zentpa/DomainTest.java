package me.maybeizen.zentpa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import me.maybeizen.zentpa.domain.CooldownLedger;
import me.maybeizen.zentpa.domain.OperationRegistry;
import me.maybeizen.zentpa.domain.RequestStore;
import me.maybeizen.zentpa.domain.RequestType;
import me.maybeizen.zentpa.domain.TpaRequest;
import org.junit.jupiter.api.Test;

class DomainTest {
  private final Fakes.Time time = new Fakes.Time();
  private final Fakes.Store journal = new Fakes.Store();
  private final RequestStore store = new RequestStore(journal, time);

  private TpaRequest request(UUID sender, UUID target, long expiry) {
    return new TpaRequest(
        UUID.randomUUID().toString(),
        sender,
        "Alice",
        target,
        "Bob",
        RequestType.TPA,
        time.millis(),
        expiry);
  }

  private TpaRequest request(UUID target) {
    return request(UUID.randomUUID(), target, 2000);
  }

  @Test
  void indexesSnapshotsAndOrderedPersistenceStayConsistent() {
    UUID target = UUID.randomUUID();
    var a = request(target);
    var b = request(target);
    assertEquals(0, store.incomingCount(target));
    assertTrue(store.incoming(target).isEmpty());
    assertEquals(RequestStore.AddResult.ADDED, store.add(a, true));
    assertEquals(RequestStore.AddResult.ALREADY_SENT, store.add(a, true));
    assertEquals(RequestStore.AddResult.TARGET_BUSY, store.add(b, false));
    assertEquals(RequestStore.AddResult.ADDED, store.add(b, true));
    assertEquals(2, store.incomingCount(target));
    var snapshot = store.incoming(target);
    assertThrows(UnsupportedOperationException.class, snapshot::clear);
    assertTrue(store.remove(a));
    assertFalse(store.remove(a));
    assertEquals(1, store.incomingCount(target));
    assertEquals(List.of(b), store.removePlayer(target));
    assertEquals(0, store.incomingCount(target));
    assertEquals(2, snapshot.size());
    assertEquals(
        List.of("insert:" + a.id(), "insert:" + b.id(), "delete:" + a.id(), "delete:" + b.id()),
        journal.writes);
  }

  @Test
  void claimsExpiryBoundariesAndStaleCallbacks() {
    var request = request(UUID.randomUUID());
    store.add(request, true);
    var first = store.claim(request);
    assertNotNull(first);
    assertNull(store.claim(request));
    assertTrue(store.finishClaim(first, false));
    var second = store.claim(request);
    assertFalse(store.finishClaim(first, true));
    time.now = 2000;
    assertFalse(store.finishClaim(second, true));
    assertNull(store.claim(request));
    assertEquals(List.of(request), store.expire(10));
    assertTrue(store.expire(10).isEmpty());
    var replacement = request(request.senderId(), request.targetId(), 3000);
    store.add(replacement, true);
    assertFalse(store.remove(request));
    assertTrue(store.finishClaim(store.claim(replacement), true));
    assertNull(store.claim(replacement));
    assertThrows(IllegalArgumentException.class, () -> store.expire(0));
  }

  @Test
  void restoreExpiryBatchesQuitAndClosedState() {
    UUID target = UUID.randomUUID();
    var a = request(target);
    var expired = request(UUID.randomUUID(), target, 1);
    store.restore(List.of(a, a, expired));
    assertEquals(1, store.incomingCount(target));
    assertTrue(journal.writes.isEmpty());
    var b = request(UUID.randomUUID(), target, 3000);
    store.add(b, true);
    time.now = 2500;
    assertEquals(List.of(a), store.expire(1));
    assertTrue(store.expire(10).isEmpty());
    assertEquals(List.of(b), store.removePlayer(b.senderId()));
    assertTrue(store.removePlayer(target).isEmpty());
    var self = request(target, target, 4000);
    store.add(self, true);
    assertEquals(List.of(self), store.removePlayer(target));
    store.close();
    store.restore(List.of(b));
    assertEquals(RequestStore.AddResult.CLOSED, store.add(b, true));
    assertNull(store.claim(b));
    assertFalse(store.remove(b));
    assertTrue(store.expire(10).isEmpty());
  }

  @Test
  void concurrentTransitionsHaveOneWinner() throws Exception {
    UUID target = UUID.randomUUID();
    AtomicInteger winners = new AtomicInteger();
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<?>> jobs = new ArrayList<>();
      for (int i = 0; i < 100; i++)
        jobs.add(
            executor.submit(
                () -> {
                  if (store.add(request(target), false) == RequestStore.AddResult.ADDED)
                    winners.incrementAndGet();
                }));
      for (var job : jobs) job.get();
    }
    assertEquals(1, winners.get());
    var value = store.incoming(target).getFirst();
    winners.set(0);
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<?>> jobs = new ArrayList<>();
      for (int i = 0; i < 100; i++)
        jobs.add(
            executor.submit(
                () -> {
                  if (store.remove(value)) winners.incrementAndGet();
                }));
      for (var job : jobs) job.get();
    }
    assertEquals(1, winners.get());
  }

  @Test
  void expiryBatchLimitAndIndexModel() {
    UUID target = UUID.randomUUID();
    for (int i = 0; i < 1000; i++) store.add(request(target), true);
    assertEquals(1000, store.incomingCount(target));
    time.now = 2000;
    assertEquals(512, store.expire(512).size());
    assertEquals(488, store.incomingCount(target));
    assertEquals(488, store.expire(512).size());
  }

  @Test
  void operationTransitionsRejectStaleAndInvalidLeases() {
    var registry = new OperationRegistry();
    UUID player = UUID.randomUUID();
    assertNull(registry.phase(player));
    assertNull(registry.lease(player));
    var first = registry.reserve(player);
    assertEquals(first, registry.lease(player));
    assertNull(registry.reserve(player));
    assertFalse(
        registry.transition(
            first, OperationRegistry.Phase.WARMING, OperationRegistry.Phase.TELEPORTING));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            registry.transition(
                first, OperationRegistry.Phase.RESERVED, OperationRegistry.Phase.COMPLETING));
    assertTrue(
        registry.transition(
            first, OperationRegistry.Phase.RESERVED, OperationRegistry.Phase.WARMING));
    assertTrue(
        registry.transition(
            first, OperationRegistry.Phase.WARMING, OperationRegistry.Phase.TELEPORTING));
    assertTrue(
        registry.transition(
            first, OperationRegistry.Phase.TELEPORTING, OperationRegistry.Phase.COMPLETING));
    assertTrue(registry.finish(first));
    assertFalse(registry.finish(first));
    var second = registry.reserve(player);
    assertFalse(registry.active(first));
    assertFalse(
        registry.transition(
            first, OperationRegistry.Phase.RESERVED, OperationRegistry.Phase.TELEPORTING));
    assertTrue(
        registry.transition(
            second, OperationRegistry.Phase.RESERVED, OperationRegistry.Phase.TELEPORTING));
    assertEquals(List.of(second), registry.close());
    assertNull(registry.reserve(player));
    assertFalse(registry.active(second));
  }

  @Test
  void cooldownRoundingExpiryZeroAndRemoval() {
    var ledger = new CooldownLedger(time);
    UUID player = UUID.randomUUID();
    assertEquals(0, ledger.remaining(player));
    ledger.start(player, 0);
    assertEquals(0, ledger.remaining(player));
    ledger.start(player, 2);
    time.now = 1001;
    assertEquals(2, ledger.remaining(player));
    time.now = 2000;
    assertEquals(1, ledger.remaining(player));
    time.now = 3000;
    assertEquals(0, ledger.remaining(player));
    ledger.start(player, 2);
    ledger.remove(player);
    assertEquals(0, ledger.remaining(player));
  }
}
