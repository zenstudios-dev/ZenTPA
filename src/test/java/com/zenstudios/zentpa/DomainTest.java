package com.zenstudios.zentpa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zenstudios.zenlib.api.teleport.TeleportState;
import com.zenstudios.zentpa.api.RequestDirection;
import com.zenstudios.zentpa.domain.OperationRegistry;
import com.zenstudios.zentpa.domain.RequestStore;
import com.zenstudios.zentpa.domain.TpaRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

final class DomainTest {

  private static final class FakeClock extends Clock {
    private final AtomicLong millis = new AtomicLong(1_000_000L);

    void advanceMillis(long delta) {
      millis.addAndGet(delta);
    }

    @Override
    public ZoneId getZone() {
      return ZoneId.of("UTC");
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return Instant.ofEpochMilli(millis.get());
    }
  }

  @Test
  void enforcesLimitsDuplicatePreventionAtomicClaimsAndExpiry() {
    FakeClock clock = new FakeClock();
    RequestStore store = new RequestStore(clock);
    UUID alice = UUID.randomUUID();
    UUID bob = UUID.randomUUID();
    UUID carol = UUID.randomUUID();

    TpaRequest r1 =
        new TpaRequest(
            "req1", alice, "Alice", bob, "Bob", RequestDirection.TO_TARGET, 1_000_000L, 1_030_000L);
    assertEquals(RequestStore.AddResult.ADDED, store.add(r1, 2, 2, false));
    assertEquals(RequestStore.AddResult.DUPLICATE_PAIR, store.add(r1, 2, 2, false));

    TpaRequest r2 =
        new TpaRequest(
            "req2",
            alice,
            "Alice",
            carol,
            "Carol",
            RequestDirection.TO_SENDER,
            1_000_000L,
            1_060_000L);
    assertEquals(RequestStore.AddResult.ADDED, store.add(r2, 2, 2, false));

    // Third outgoing exceeds limit=2
    TpaRequest r3 =
        new TpaRequest(
            "req3",
            alice,
            "Alice",
            UUID.randomUUID(),
            "Dave",
            RequestDirection.TO_TARGET,
            1_000_000L,
            1_060_000L);
    assertEquals(RequestStore.AddResult.OUTGOING_LIMIT_REACHED, store.add(r3, 2, 2, false));

    // Concurrent claim allows exactly one winner
    var claim1 = store.claim("req1");
    var claim2 = store.claim("req1");
    assertTrue(claim1.isPresent());
    assertTrue(claim2.isEmpty());
    assertTrue(store.finishClaim(claim1.get(), true));
    assertTrue(store.findById("req1").isEmpty());

    // Advance past r2 expiry
    clock.advanceMillis(65_000L);
    List<TpaRequest> expired = store.expireDue(10);
    assertEquals(1, expired.size());
    assertEquals("req2", expired.getFirst().id());
    assertEquals(0, store.totalPending());
  }

  @Test
  void operationRegistryPreventsOverlappingTeleportsAndStaleFinish() {
    OperationRegistry registry = new OperationRegistry();
    UUID player = UUID.randomUUID();

    var lease1 = registry.reserve(player).orElseThrow();
    assertTrue(registry.reserve(player).isEmpty());
    assertTrue(registry.transition(lease1, TeleportState.PREPARING, TeleportState.WARMING_UP));
    assertTrue(registry.transition(lease1, TeleportState.WARMING_UP, TeleportState.EXECUTING));
    assertTrue(registry.finish(lease1));

    var lease2 = registry.reserve(player).orElseThrow();
    assertFalse(registry.finish(lease1)); // stale lease cannot retire lease2
    assertTrue(registry.isActive(lease2));
    assertTrue(registry.finish(lease2));
  }
}
