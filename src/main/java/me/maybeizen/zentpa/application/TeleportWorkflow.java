package me.maybeizen.zentpa.application;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import me.maybeizen.zentpa.application.port.PlayerGateway;
import me.maybeizen.zentpa.application.port.PlayerGateway.Destination;
import me.maybeizen.zentpa.application.port.Presentation;
import me.maybeizen.zentpa.application.port.TaskHandle;
import me.maybeizen.zentpa.application.port.TaskScheduler;
import me.maybeizen.zentpa.domain.OperationRegistry;
import me.maybeizen.zentpa.domain.OperationRegistry.Lease;
import me.maybeizen.zentpa.domain.OperationRegistry.Phase;

public final class TeleportWorkflow {
  private final OperationRegistry operations = new OperationRegistry();
  private final Map<Lease, TaskHandle> tasks = new ConcurrentHashMap<>();
  private final TaskScheduler scheduler;
  private final PlayerGateway players;
  private final Presentation presentation;
  private final Payments payments;
  private final Supplier<Settings> settings;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final Logger logger;

  private static final class Countdown {
    private int remaining;

    private Countdown(int seconds) {
      remaining = seconds;
    }

    private int tick() {
      return --remaining;
    }
  }

  public TeleportWorkflow(
      TaskScheduler scheduler,
      PlayerGateway players,
      Presentation presentation,
      Payments payments,
      Supplier<Settings> settings,
      Logger logger) {
    this.scheduler = scheduler;
    this.players = players;
    this.presentation = presentation;
    this.payments = payments;
    this.settings = settings;
    this.logger = logger;
  }

  public Lease reserve(UUID player) {
    return operations.reserve(player);
  }

  public boolean active(Lease lease) {
    return operations.active(lease);
  }

  public boolean warming(UUID player) {
    Phase phase = operations.phase(player);
    return phase == Phase.RESERVED || phase == Phase.WARMING;
  }

  public void finish(Lease lease) {
    operations.finish(lease);
    TaskHandle task = tasks.remove(lease);
    if (task != null) task.cancel();
  }

  public void quit(UUID player) {
    Lease lease = operations.lease(player);
    if (lease != null) finish(lease);
  }

  public void cancelMovement(UUID player) {
    Lease lease = operations.lease(player);
    if (lease == null || !warming(player)) return;
    finish(lease);
    presentation.message(player, "teleport-cancelled");
    presentation.title(player, Presentation.TitleKind.CANCELLED);
    presentation.sound(player, "cancelled");
  }

  public void close() {
    operations.close().forEach(this::finish);
    tasks.values().forEach(TaskHandle::cancel);
    tasks.clear();
  }

  public boolean checkCosts(UUID player) {
    Payments.Result result = payments.check(player, payments.quote(player));
    if (result != Payments.Result.SUCCESS) costMessage(player, result);
    return result == Payments.Result.SUCCESS;
  }

  public void begin(Destination destination, Lease lease) {
    if (!active(lease)) return;
    int seconds = settings.get().warmupSeconds();
    if (seconds == 0) {
      teleport(destination, lease, Phase.RESERVED);
      return;
    }
    if (!operations.transition(lease, Phase.RESERVED, Phase.WARMING)) return;
    presentation.message(lease.player(), "teleport-warmup", Map.of("seconds", "" + seconds));
    presentation.title(lease.player(), Presentation.TitleKind.TELEPORTING);
    Countdown countdown = new Countdown(seconds);
    TaskHandle task =
        scheduler.repeatPlayer(
            lease.player(),
            handle -> {
              if (!active(lease)) {
                handle.cancel();
                return;
              }
              int remaining = countdown.tick();
              if (remaining == 0) {
                handle.cancel();
                teleport(destination, lease, Phase.WARMING);
              } else
                presentation.message(
                    lease.player(), "teleport-countdown", Map.of("seconds", "" + remaining));
            },
            () -> finish(lease),
            20L);
    if (task == null) {
      finish(lease);
      return;
    }
    tasks.put(lease, task);
    if (!active(lease)) {
      tasks.remove(lease, task);
      task.cancel();
    }
  }

  private void teleport(Destination destination, Lease lease, Phase expected) {
    if (!active(lease)) return;
    Payments.Quote quote = payments.quote(lease.player());
    Payments.Result result = payments.check(lease.player(), quote);
    if (result != Payments.Result.SUCCESS) {
      costMessage(lease.player(), result);
      finish(lease);
      return;
    }
    if (!operations.transition(lease, expected, Phase.TELEPORTING)) return;
    try {
      players
          .teleport(lease.player(), destination)
          .whenComplete(
              (success, error) ->
                  scheduler.player(
                      lease.player(),
                      () -> complete(lease, quote, Boolean.TRUE.equals(success), error),
                      () -> finish(lease)));
    } catch (RuntimeException e) {
      failed(lease, e);
    }
  }

  private void complete(Lease lease, Payments.Quote quote, boolean success, Throwable error) {
    if (!operations.transition(lease, Phase.TELEPORTING, Phase.COMPLETING)) return;
    try {
      if (!success || error != null) {
        failed(lease, error);
        return;
      }
      Payments.Result payment = payments.charge(lease.player(), quote);
      if (payment != Payments.Result.SUCCESS) {
        costMessage(lease.player(), payment);
        logger.warning("Teleport completed but payment failed for " + lease.player());
      }
      players.arrivalEffects(lease.player(), settings.get());
      presentation.message(lease.player(), "teleport-success");
      presentation.title(lease.player(), Presentation.TitleKind.SUCCESS);
      presentation.sound(lease.player(), "teleport");
    } finally {
      finish(lease);
    }
  }

  private void failed(Lease lease, Throwable error) {
    presentation.message(lease.player(), "teleport-failed");
    finish(lease);
    if (error != null) logger.log(Level.WARNING, "Teleport failed for " + lease.player(), error);
  }

  private void costMessage(UUID player, Payments.Result result) {
    Settings current = settings.get();
    switch (result) {
      case INSUFFICIENT_HUNGER ->
          presentation.message(
              player, "insufficient-hunger", Map.of("hunger", "" + current.hungerCost()));
      case INSUFFICIENT_XP ->
          presentation.message(player, "insufficient-xp", Map.of("xp", "" + current.xpCost()));
      case INSUFFICIENT_CURRENCY ->
          presentation.message(
              player,
              "insufficient-currency",
              Map.of("amount", String.format(Locale.ROOT, "%.2f", current.currencyCost())));
      case ECONOMY_UNAVAILABLE -> presentation.message(player, "economy-unavailable");
      case PAYMENT_FAILED -> presentation.message(player, "payment-failed");
      default -> throw new IllegalArgumentException("Not a cost failure: " + result);
    }
  }
}
