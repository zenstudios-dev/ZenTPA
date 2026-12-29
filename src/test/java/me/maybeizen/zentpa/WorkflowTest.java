package me.maybeizen.zentpa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import me.maybeizen.zentpa.application.Payments;
import me.maybeizen.zentpa.application.PlaceholderValues;
import me.maybeizen.zentpa.application.Preferences;
import me.maybeizen.zentpa.application.RequestService;
import me.maybeizen.zentpa.application.Settings;
import me.maybeizen.zentpa.application.TeleportWorkflow;
import me.maybeizen.zentpa.domain.CooldownLedger;
import me.maybeizen.zentpa.domain.RequestStore;
import me.maybeizen.zentpa.domain.RequestType;
import me.maybeizen.zentpa.domain.TpaRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorkflowTest {
  Fakes.Time time;
  Fakes.Players players;
  Fakes.Scheduler scheduler;
  Fakes.Messages messages;
  Fakes.Store persistence;
  Fakes.Economy economy;
  Payments payments;
  TeleportWorkflow teleports;
  Preferences preferences;
  RequestStore store;
  CooldownLedger cooldowns;
  RequestService requests;
  me.maybeizen.zentpa.application.Settings settings;

  @BeforeEach
  void setup() {
    time = new Fakes.Time();
    players = new Fakes.Players();
    scheduler = new Fakes.Scheduler();
    messages = new Fakes.Messages();
    persistence = new Fakes.Store();
    economy = new Fakes.Economy();
    settings = Fakes.settings(1);
    payments = new Payments(() -> settings, () -> economy, players, Logger.getLogger("test"));
    teleports =
        new TeleportWorkflow(
            scheduler, players, messages, payments, () -> settings, Logger.getLogger("test"));
    preferences = new Preferences(() -> settings, persistence);
    store = new RequestStore(persistence, time);
    cooldowns = new CooldownLedger(time);
    requests =
        new RequestService(
            () -> settings,
            messages,
            cooldowns,
            preferences,
            teleports,
            store,
            scheduler,
            players,
            time);
    requests.start(List.of());
  }

  void send() {
    requests.send(players.find(players.alice), players.find(players.bob), RequestType.TPA);
  }

  void accept() {
    requests.accept(players.find(players.bob), null);
  }

  @Test
  void successKeepsReservationAndChargesOnceAfterArrival() {
    send();
    accept();
    assertTrue(teleports.warming(players.alice));
    scheduler.tick();
    assertEquals(1, players.teleports);
    assertNull(teleports.reserve(players.alice));
    assertEquals(0, economy.withdrawals);
    players.teleport.complete(true);
    players.teleport.complete(true);
    assertEquals(1, economy.withdrawals);
    assertEquals(18, players.hunger(players.alice));
    assertEquals(7, players.levels(players.alice));
    assertEquals(1, players.effects);
    assertTrue(messages.contains("teleport-success"));
    assertNotNull(teleports.reserve(players.alice));
  }

  @Test
  void failedAndExceptionalTeleportsDoNotCharge() {
    settings = Fakes.settings(0);
    send();
    accept();
    players.teleport.complete(false);
    assertTrue(messages.contains("teleport-failed"));
    players.teleport = new CompletableFuture<>();
    send();
    accept();
    players.teleport.completeExceptionally(new IllegalStateException("test"));
    assertEquals(0, economy.withdrawals);
    assertEquals(20, players.hunger(players.alice));
    assertEquals(0, players.effects);
  }

  @Test
  void synchronousFailureReleasesReservation() {
    settings = Fakes.settings(0);
    players.failure = new IllegalStateException("test");
    send();
    accept();
    assertTrue(messages.contains("teleport-failed"));
    assertNotNull(teleports.reserve(players.alice));
  }

  @Test
  void movementCancelsOnlyWarmupAndCostsAreRechecked() {
    send();
    accept();
    teleports.cancelMovement(players.alice);
    scheduler.tick();
    assertEquals(0, players.teleports);
    assertTrue(messages.contains("teleport-cancelled"));
    send();
    accept();
    players.hunger.put(players.alice, 0);
    scheduler.tick();
    assertEquals(0, players.teleports);
    assertTrue(messages.contains("insufficient-hunger"));
    teleports.cancelMovement(players.bob);
    assertFalse(teleports.warming(players.bob));
  }

  @Test
  void cancellationDuringCrossRegionHandoffWins() {
    send();
    scheduler.defer = true;
    accept();
    requests.cancel(players.find(players.alice));
    scheduler.drain();
    scheduler.tick();
    assertEquals(0, players.teleports);
    assertFalse(teleports.warming(players.alice));
  }

  @Test
  void rejectedSchedulerRetiresClaimAndOperation() {
    send();
    scheduler.reject = true;
    accept();
    assertFalse(teleports.warming(players.alice));
    assertFalse(requests.hasOutgoing(players.alice));
    scheduler.reject = false;
    send();
    accept();
    scheduler.reject = true;
    scheduler.tick();
    players.teleport.complete(true);
    assertEquals(0, economy.withdrawals);
    assertNotNull(teleports.reserve(players.alice));
  }

  @Test
  void rejectedWarmupTaskAndRetirementReleaseReservation() {
    var lease = teleports.reserve(players.alice);
    scheduler.reject = true;
    teleports.begin(players.location(players.bob), lease);
    assertFalse(teleports.active(lease));
    scheduler.reject = false;
    lease = teleports.reserve(players.alice);
    teleports.begin(players.location(players.bob), lease);
    scheduler.repeated.getLast().retired.run();
    assertFalse(teleports.active(lease));
  }

  @Test
  void staleCompletionCannotAffectReplacementAndShutdownRejectsWork() {
    settings = Fakes.settings(0);
    send();
    accept();
    teleports.quit(players.alice);
    var replacement = teleports.reserve(players.alice);
    players.teleport.complete(true);
    assertTrue(teleports.active(replacement));
    assertEquals(0, economy.withdrawals);
    requests.cancelAll();
    assertNull(teleports.reserve(players.alice));
    assertEquals(0, requests.getIncomingCount(players.bob));
  }

  @Test
  void affordabilityFailureLeavesRequestRetryableAndBusyOperationDoesToo() {
    send();
    players.hunger.put(players.alice, 0);
    accept();
    assertTrue(requests.hasOutgoing(players.alice));
    players.hunger.put(players.alice, 20);
    var busy = teleports.reserve(players.alice);
    accept();
    assertTrue(messages.contains("teleport-already-pending"));
    teleports.finish(busy);
    accept();
    scheduler.tick();
    assertEquals(1, players.teleports);
  }

  @Test
  void expiryAndQuitClearBothDirections() {
    send();
    time.now += 60000;
    scheduler.expiry.run();
    assertFalse(requests.hasOutgoing(players.alice));
    assertTrue(messages.contains("request-expired"));
    send();
    requests.handlePlayerQuit(players.find(players.bob));
    assertFalse(requests.hasOutgoing(players.alice));
    send();
    requests.handlePlayerQuit(players.find(players.alice));
    assertEquals(0, requests.getIncomingCount(players.bob));
  }

  @Test
  void listDenyToggleAndPlaceholderValues() {
    var values = new PlaceholderValues(preferences, requests, cooldowns);
    assertEquals("true", values.apply(players.bob, "accepting"));
    requests.list(players.find(players.bob));
    assertTrue(messages.contains("list-empty"));
    send();
    assertEquals("1", values.apply(players.bob, "incoming_count"));
    assertEquals("1", values.apply(players.alice, "outgoing_count"));
    requests.list(players.find(players.alice));
    requests.list(players.find(players.bob));
    assertTrue(messages.contains("list-entry-outgoing"));
    requests.deny(players.find(players.bob), "Alice");
    assertTrue(messages.contains("request-denied"));
    requests.toggle(players.find(players.bob));
    send();
    assertTrue(messages.contains("target-not-accepting"));
    assertEquals("false", values.apply(players.bob, "accepting"));
    preferences.restore(Map.of(players.bob, true));
    preferences.close();
    assertTrue(preferences.toggle(players.bob));
    assertNull(values.apply(players.bob, "unknown"));
    assertEquals("0", values.apply(players.bob, "cooldown"));
  }

  @Test
  void selfOfflineMissingAndMultipleRequests() {
    requests.send(players.find(players.alice), players.find(players.alice), RequestType.TPA);
    assertTrue(messages.contains("cannot-target-self"));
    accept();
    assertTrue(messages.contains("no-pending"));
    requests.cancel(players.find(players.alice));
    assertTrue(messages.contains("no-outgoing"));
    send();
    send();
    assertTrue(messages.contains("already-sent"));
    requests.accept(players.find(players.bob), "missing");
    assertTrue(messages.contains("no-pending-from"));
    var other =
        new TpaRequest(
            "other",
            UUID.randomUUID(),
            "Other",
            players.bob,
            "Bob",
            RequestType.TPA,
            time.now,
            time.now + 10000);
    store.add(other, true);
    accept();
    assertTrue(messages.contains("multiple-pending"));
    store.remove(other);
    players.online.remove(players.alice);
    accept();
    assertTrue(messages.contains("sender-offline"));
  }

  @Test
  void tpahereMovesTargetAndDuplicateAcceptanceHasNoEffect() {
    requests.send(players.find(players.alice), players.find(players.bob), RequestType.TPA_HERE);
    accept();
    accept();
    scheduler.tick();
    players.teleport.complete(true);
    assertEquals(1, economy.withdrawals);
    assertEquals(18, players.hunger(players.bob));
  }

  @Test
  void paymentFailureDoesNotDeductHungerOrLevels() {
    settings = Fakes.settings(0);
    economy.successful = false;
    send();
    accept();
    players.teleport.complete(true);
    assertTrue(messages.contains("payment-failed"));
    assertEquals(20, players.hunger(players.alice));
    assertEquals(10, players.levels(players.alice));
  }

  @Test
  void deadlinesDuringHandoffAndShutdownDuringWarmupCannotTeleport() {
    send();
    scheduler.defer = true;
    accept();
    time.now += 60000;
    scheduler.drain();
    scheduler.tick();
    assertEquals(0, players.teleports);
    scheduler.expiry.run();
    assertFalse(requests.hasOutgoing(players.alice));
    scheduler.defer = false;
    send();
    accept();
    requests.cancelAll();
    scheduler.tick();
    assertEquals(0, players.teleports);
  }

  @Test
  void movementDuringInFlightTeleportDoesNotCancelArrival() {
    send();
    accept();
    scheduler.tick();
    teleports.cancelMovement(players.alice);
    assertNull(teleports.reserve(players.alice));
    players.teleport.complete(true);
    assertEquals(1, economy.withdrawals);
    assertFalse(messages.contains("teleport-cancelled"));
  }

  @Test
  void bypassAndSingleIncomingPolicyAreEnforced() {
    settings =
        new Settings(
            60, 10, true, false, 1, true, 2, 3, 5, false, 0, 0, 0, 0, true, 1, 1, 1, true, Map.of(),
            false);
    players.bypass = true;
    economy.failCheck = true;
    economy.failWithdrawal = true;
    send();
    accept();
    scheduler.tick();
    players.teleport.complete(true);
    assertEquals(0, economy.withdrawals);
    assertEquals(20, players.hunger(players.alice));
    players.bypass = false;
    cooldowns.start(players.alice, 10);
    send();
    assertTrue(messages.contains("cooldown"));
    time.now += 10000;
    send();
    var other =
        new me.maybeizen.zentpa.application.port.PlayerGateway.PlayerRef(
            UUID.randomUUID(), "Other");
    requests.send(other, players.find(players.bob), RequestType.TPA);
    assertTrue(messages.contains("target-has-pending"));
  }

  @Test
  void paymentResultsAndProviderFailuresAreExplicit() {
    UUID player = players.alice;
    var quote = payments.quote(player);
    players.hunger.put(player, 0);
    assertEquals(Payments.Result.INSUFFICIENT_HUNGER, payments.check(player, quote));
    players.hunger.put(player, 20);
    players.xp.put(player, 0);
    assertEquals(Payments.Result.INSUFFICIENT_XP, payments.check(player, quote));
    players.xp.put(player, 10);
    assertEquals(
        Payments.Result.ECONOMY_UNAVAILABLE,
        payments.check(player, new Payments.Quote(0, 0, 5, null)));
    economy.affordable = false;
    assertEquals(Payments.Result.INSUFFICIENT_CURRENCY, payments.check(player, quote));
    economy.failCheck = true;
    assertEquals(Payments.Result.ECONOMY_UNAVAILABLE, payments.check(player, quote));
    economy.failWithdrawal = true;
    assertEquals(Payments.Result.PAYMENT_FAILED, payments.charge(player, quote));
    assertEquals(
        Payments.Result.SUCCESS, payments.charge(player, new Payments.Quote(0, 0, 0, null)));
  }
}
