package me.maybeizen.zentpa.application;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import me.maybeizen.zentpa.application.port.PlayerGateway;
import me.maybeizen.zentpa.application.port.PlayerGateway.PlayerRef;
import me.maybeizen.zentpa.application.port.Presentation;
import me.maybeizen.zentpa.application.port.TaskHandle;
import me.maybeizen.zentpa.application.port.TaskScheduler;
import me.maybeizen.zentpa.domain.CooldownLedger;
import me.maybeizen.zentpa.domain.RequestStore;
import me.maybeizen.zentpa.domain.RequestType;
import me.maybeizen.zentpa.domain.TpaRequest;

public final class RequestService {
  private final Supplier<Settings> settings;
  private final Presentation presentation;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final CooldownLedger cooldowns;

  private final Preferences toggles;
  private final TeleportWorkflow teleports;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final RequestStore store;

  private final TaskScheduler scheduler;
  private final PlayerGateway players;
  private final Clock clock;
  private TaskHandle expiryTask;

  public RequestService(
      Supplier<Settings> settings,
      Presentation presentation,
      CooldownLedger cooldowns,
      Preferences toggles,
      TeleportWorkflow teleports,
      RequestStore store,
      TaskScheduler scheduler,
      PlayerGateway players,
      Clock clock) {
    this.settings = settings;
    this.presentation = presentation;
    this.cooldowns = cooldowns;
    this.toggles = toggles;
    this.teleports = teleports;
    this.store = store;
    this.scheduler = scheduler;
    this.players = players;
    this.clock = clock;
  }

  public void start(List<TpaRequest> requests) {
    store.restore(requests);
    expiryTask = scheduler.repeatAsync(() -> store.expire(512).forEach(this::notifyExpired), 1);
  }

  public void send(PlayerRef sender, PlayerRef target, RequestType type) {
    UUID senderId = sender.id();
    UUID targetId = target.id();
    if (senderId.equals(targetId)) {
      presentation.message(sender.id(), "cannot-target-self");
      return;
    }
    if (!toggles.accepting(targetId)) {
      presentation.message(sender.id(), "target-not-accepting", Map.of("player", target.name()));
      return;
    }
    if (!players.permission(sender.id(), "zentpa.bypass.cooldown")
        && cooldowns.remaining(senderId) > 0) {
      presentation.message(
          sender.id(), "cooldown", Map.of("time", "" + cooldowns.remaining(senderId)));
      return;
    }
    var current = settings.get();
    long now = clock.millis();
    expireSender(senderId);
    TpaRequest request =
        new TpaRequest(
            UUID.randomUUID().toString(),
            senderId,
            sender.name(),
            targetId,
            target.name(),
            type,
            now,
            now + current.requestTimeout() * 1000L);
    switch (store.add(request, current.allowMultipleIncoming())) {
      case ALREADY_SENT -> {
        presentation.message(sender.id(), "already-sent");
        return;
      }
      case TARGET_BUSY -> {
        presentation.message(
            sender.id(), "target-has-pending", Map.of("player", request.targetName()));
        return;
      }
      case CLOSED -> {
        return;
      }
      default -> {}
    }
    cooldowns.start(senderId, settings.get().cooldown());
    presentation.message(
        sender.id(),
        type == RequestType.TPA ? "request-sent" : "request-sent-here",
        Map.of("player", request.targetName(), "timeout", "" + current.requestTimeout()));
    notify(
        targetId,
        type == RequestType.TPA ? "request-received" : "request-received-here",
        Map.of("sender", request.senderName()),
        "request-received");
    presentation.sound(sender.id(), "request-sent");
  }

  public void accept(PlayerRef target, String senderName) {
    TpaRequest request = resolveIncoming(target, senderName);
    if (request == null) return;
    RequestStore.Claim claim = store.claim(request);
    if (claim == null) return;
    PlayerRef sender = players.find(request.senderId());
    if (sender == null) {
      store.finishClaim(claim, true);
      presentation.message(target.id(), "sender-offline");
      return;
    }
    PlayerRef teleporter = request.type() == RequestType.TPA ? sender : target;
    PlayerRef destination = request.type() == RequestType.TPA ? target : sender;
    // Reserve before dispatching so concurrent accepts cannot start overlapping teleports.
    var operation = teleports.reserve(teleporter.id());
    if (operation == null) {
      store.finishClaim(claim, false);
      presentation.message(target.id(), "teleport-already-pending");
      return;
    }
    Acceptance acceptance = new Acceptance(claim, target, teleporter, destination, operation);
    scheduler.player(
        destination.id(),
        () -> captureDestination(acceptance),
        () -> retireAcceptance(acceptance, true, true));
  }

  private record Acceptance(
      RequestStore.Claim claim,
      PlayerRef target,
      PlayerRef teleporter,
      PlayerRef destination,
      me.maybeizen.zentpa.domain.OperationRegistry.Lease operation) {}

  private void captureDestination(Acceptance acceptance) {
    try {
      var location = players.location(acceptance.destination().id());
      scheduler.player(
          acceptance.teleporter().id(),
          () -> completeAcceptance(acceptance, location),
          () -> retireAcceptance(acceptance, false, false));
    } catch (RuntimeException error) {
      retireAcceptance(acceptance, false, false);
      presentation.message(acceptance.target().id(), "teleport-failed");
    }
  }

  private void retireAcceptance(Acceptance acceptance, boolean consume, boolean disconnected) {
    store.finishClaim(acceptance.claim(), consume);
    teleports.finish(acceptance.operation());
    if (disconnected) presentation.message(acceptance.target().id(), "sender-offline");
  }

  private void completeAcceptance(
      Acceptance acceptance,
      me.maybeizen.zentpa.application.port.PlayerGateway.Destination location) {
    if (!teleports.active(acceptance.operation())) {
      store.finishClaim(acceptance.claim(), false);
      return;
    }
    if (!teleports.checkCosts(acceptance.teleporter().id())) {
      retireAcceptance(acceptance, false, false);
      presentation.message(acceptance.target().id(), "teleport-cost-failed");
      return;
    }
    if (!store.finishClaim(acceptance.claim(), true)) {
      teleports.finish(acceptance.operation());
      return;
    }
    TpaRequest request = acceptance.claim().request();
    boolean here = request.type() == RequestType.TPA_HERE;
    notify(
        request.senderId(),
        here ? "request-accepted-here" : "request-accepted",
        Map.of("player", request.targetName()),
        "accepted");
    notify(
        request.targetId(),
        here ? "request-accepted-here-target" : "request-accepted-target",
        Map.of("player", request.senderName()),
        "accepted");
    teleports.begin(location, acceptance.operation());
  }

  public void deny(PlayerRef target, String senderName) {
    TpaRequest request = resolveIncoming(target, senderName);
    if (request == null || !store.remove(request)) return;
    presentation.message(
        target.id(), "request-denied-target", Map.of("player", request.senderName()));
    presentation.sound(target.id(), "denied");
    notify(request.senderId(), "request-denied", Map.of("player", request.targetName()), "denied");
  }

  public void cancel(PlayerRef sender) {
    TpaRequest request = store.outgoing(sender.id());
    if (request == null || !store.remove(request)) {
      presentation.message(sender.id(), "no-outgoing");
      return;
    }
    presentation.message(sender.id(), "request-cancelled");
    presentation.sound(sender.id(), "cancelled");
    notify(
        request.targetId(),
        "request-cancelled-target",
        Map.of("player", request.senderName()),
        "cancelled");
  }

  public void list(PlayerRef player) {
    List<TpaRequest> incoming = store.incoming(player.id());
    TpaRequest outgoing = store.outgoing(player.id());
    if (incoming.isEmpty() && outgoing == null) {
      presentation.message(player.id(), "list-empty");
      return;
    }
    presentation.message(player.id(), "list-header");
    for (TpaRequest request : incoming) {
      presentation.raw(
          player.id(),
          request.type() == RequestType.TPA ? "list-entry-incoming" : "list-entry-incoming-here",
          Map.of("sender", request.senderName()));
    }
    if (outgoing != null)
      presentation.raw(player.id(), "list-entry-outgoing", Map.of("target", outgoing.targetName()));
    presentation.message(player.id(), "list-footer");
  }

  public boolean toggle(PlayerRef player) {
    return toggles.toggle(player.id());
  }

  public void handlePlayerQuit(PlayerRef player) {
    UUID id = player.id();
    teleports.quit(id);
    for (TpaRequest request : store.removePlayer(id)) {
      if (request.senderId().equals(id)) {
        notify(
            request.targetId(),
            "request-cancelled-target",
            Map.of("player", request.senderName()),
            null);
      } else {
        notify(request.senderId(), "request-expired", Map.of("player", request.targetName()), null);
      }
    }
  }

  public void cancelAll() {
    store.close();
    if (expiryTask != null) expiryTask.cancel();
    teleports.close();
  }

  public int getIncomingCount(UUID id) {
    return store.incomingCount(id);
  }

  public boolean hasOutgoing(UUID id) {
    return store.outgoing(id) != null;
  }

  private TpaRequest resolveIncoming(PlayerRef target, String senderName) {
    for (TpaRequest request : store.incoming(target.id())) {
      if (request.expiresAt() <= clock.millis() && store.remove(request)) notifyExpired(request);
    }
    List<TpaRequest> requests = store.incoming(target.id());
    if (requests.isEmpty()) {
      presentation.message(target.id(), "no-pending");
      return null;
    }
    if (senderName == null) {
      if (requests.size() == 1) return requests.getFirst();
      presentation.message(target.id(), "multiple-pending");
      return null;
    }
    TpaRequest request =
        requests.stream()
            .filter(r -> r.senderName().equalsIgnoreCase(senderName))
            .findFirst()
            .orElse(null);
    if (request == null)
      presentation.message(target.id(), "no-pending-from", Map.of("player", senderName));
    return request;
  }

  private void notifyExpired(TpaRequest request) {
    notify(
        request.senderId(), "request-expired", Map.of("player", request.targetName()), "cancelled");
    notify(
        request.targetId(), "request-expired-target", Map.of("player", request.senderName()), null);
  }

  private void notify(UUID id, String key, Map<String, String> values, String sound) {
    presentation.message(id, key, values);
    if (sound != null) presentation.sound(id, sound);
  }

  private void expireSender(UUID sender) {
    TpaRequest existing = store.outgoing(sender);
    if (existing != null && existing.expiresAt() <= clock.millis() && store.remove(existing))
      notifyExpired(existing);
  }
}
