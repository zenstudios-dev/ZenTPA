package com.zenstudios.zentpa.application;

import com.zenstudios.zenlib.api.ScheduledTask;
import com.zenstudios.zenlib.api.ZenLibApi;
import com.zenstudios.zenlib.api.cooldown.CooldownTracker;
import com.zenstudios.zenlib.api.economy.EconomyProvider;
import com.zenstudios.zenlib.api.economy.EconomyResult;
import com.zenstudios.zenlib.api.message.MessageBundle;
import com.zenstudios.zenlib.api.message.MessagePlaceholder;
import com.zenstudios.zenlib.api.teleport.TeleportState;
import com.zenstudios.zentpa.api.PlayerPreferencesView;
import com.zenstudios.zentpa.api.RequestDirection;
import com.zenstudios.zentpa.api.RequestStatus;
import com.zenstudios.zentpa.api.TeleportRequestView;
import com.zenstudios.zentpa.api.ZenTpaApi;
import com.zenstudios.zentpa.api.event.TeleportRequestAcceptEvent;
import com.zenstudios.zentpa.api.event.TeleportRequestCancelEvent;
import com.zenstudios.zentpa.api.event.TeleportRequestCompleteEvent;
import com.zenstudios.zentpa.api.event.TeleportRequestCreateEvent;
import com.zenstudios.zentpa.api.event.TeleportRequestDenyEvent;
import com.zenstudios.zentpa.api.event.TeleportRequestExpireEvent;
import com.zenstudios.zentpa.config.ZenTpaConfig;
import com.zenstudios.zentpa.domain.OperationRegistry;
import com.zenstudios.zentpa.domain.OperationRegistry.Lease;
import com.zenstudios.zentpa.domain.PlayerPreferences;
import com.zenstudios.zentpa.domain.RequestStore;
import com.zenstudios.zentpa.domain.TpaRequest;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Core Folia-safe teleportation request coordinator implementing {@link ZenTpaApi}.
 *
 * <p>All player state reads/writes, destination captures, safety validations, economy charges, and
 * presentation run on owning entity/region threads via {@link ZenLibApi#scheduler()}.
 */
public final class TpaService implements ZenTpaApi, AutoCloseable {

  private final Plugin plugin;
  private final ZenLibApi zenLib;
  private final Supplier<ZenTpaConfig> configSupplier;
  private final MessageBundle messages;
  private final PreferenceService preferences;
  private final RequestStore store;
  private final OperationRegistry operations;
  private final CooldownTracker<UUID> requestCooldowns;
  private final CooldownTracker<UUID> teleportCooldowns;
  private final Clock clock;

  private final ConcurrentHashMap<Lease, ScheduledTask> warmupTasks = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<UUID, Location> warmupOrigins = new ConcurrentHashMap<>();
  private ScheduledTask expirySweepTask;

  public TpaService(
      Plugin plugin,
      ZenLibApi zenLib,
      Supplier<ZenTpaConfig> configSupplier,
      MessageBundle messages,
      PreferenceService preferences,
      Clock clock) {
    this.plugin = Objects.requireNonNull(plugin, "plugin");
    this.zenLib = Objects.requireNonNull(zenLib, "zenLib");
    this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier");
    this.messages = Objects.requireNonNull(messages, "messages");
    this.preferences = Objects.requireNonNull(preferences, "preferences");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.store = new RequestStore(clock);
    this.operations = new OperationRegistry();
    this.requestCooldowns = zenLib.cooldowns().createTracker(clock);
    this.teleportCooldowns = zenLib.cooldowns().createTracker(clock);
  }

  public void start() {
    expirySweepTask =
        zenLib
            .scheduler()
            .runAsyncRepeating(
                plugin,
                () -> {
                  List<TpaRequest> expired = store.expireDue(256);
                  for (TpaRequest req : expired) {
                    notifyExpired(req);
                  }
                  requestCooldowns.pruneExpired();
                  teleportCooldowns.pruneExpired();
                },
                1L,
                1L,
                TimeUnit.SECONDS);
  }

  @Override
  public Optional<TeleportRequestView> createRequest(
      UUID senderId, UUID targetId, RequestDirection direction) {
    Player sender = Bukkit.getPlayer(senderId);
    Player target = Bukkit.getPlayer(targetId);
    if (sender == null || target == null) {
      return Optional.empty();
    }
    return sendRequest(sender, target, direction);
  }

  public Optional<TeleportRequestView> sendRequest(
      Player sender, Player target, RequestDirection direction) {
    ZenTpaConfig cfg = configSupplier.get();
    UUID senderId = sender.getUniqueId();
    UUID targetId = target.getUniqueId();

    if (senderId.equals(targetId)) {
      messages.send(sender, "cannot-target-self");
      return Optional.empty();
    }

    PlayerPreferences targetPrefs = preferences.get(targetId);
    if (!targetPrefs.acceptingRequests() || targetPrefs.isIgnoring(senderId)) {
      messages.send(
          sender, "target-not-accepting", MessagePlaceholder.unparsed("player", target.getName()));
      return Optional.empty();
    }

    if (!sender.hasPermission("zentpa.bypass.world")) {
      if (cfg.disabledWorlds().contains(sender.getWorld().getName())
          || cfg.disabledWorlds().contains(target.getWorld().getName())) {
        messages.send(sender, "world-disabled");
        return Optional.empty();
      }
      if (!cfg.allowCrossWorld()
          && !sender.getWorld().getUID().equals(target.getWorld().getUID())) {
        messages.send(sender, "cross-world-disabled");
        return Optional.empty();
      }
    }

    if (!sender.hasPermission("zentpa.bypass.cooldown")) {
      long rem =
          Math.max(
              requestCooldowns.remainingSeconds(senderId),
              teleportCooldowns.remainingSeconds(senderId));
      if (rem > 0) {
        messages.send(sender, "cooldown", MessagePlaceholder.number("time", rem));
        return Optional.empty();
      }
    }

    long now = clock.millis();
    String id = UUID.randomUUID().toString().substring(0, 8);
    TpaRequest request =
        new TpaRequest(
            id,
            senderId,
            sender.getName(),
            targetId,
            target.getName(),
            direction,
            now,
            now + cfg.requestTimeoutSeconds() * 1000L);

    TeleportRequestView pendingView = request.toView(RequestStatus.PENDING);
    TeleportRequestCreateEvent event =
        new TeleportRequestCreateEvent(pendingView, !zenLib.scheduler().isGlobalTickThread());
    Bukkit.getPluginManager().callEvent(event);
    if (event.isCancelled()) {
      return Optional.empty();
    }

    boolean bypassLimits = sender.hasPermission("zentpa.bypass.requestlimit");
    RequestStore.AddResult add =
        store.add(request, cfg.maxOutgoingRequests(), cfg.maxIncomingRequests(), bypassLimits);
    switch (add) {
      case DUPLICATE_PAIR -> {
        messages.send(
            sender, "already-sent", MessagePlaceholder.unparsed("player", target.getName()));
        return Optional.empty();
      }
      case OUTGOING_LIMIT_REACHED -> {
        messages.send(
            sender,
            "outgoing-limit",
            MessagePlaceholder.number("limit", cfg.maxOutgoingRequests()));
        return Optional.empty();
      }
      case INCOMING_LIMIT_REACHED -> {
        messages.send(
            sender, "target-has-pending", MessagePlaceholder.unparsed("player", target.getName()));
        return Optional.empty();
      }
      case CLOSED -> {
        return Optional.empty();
      }
      case ADDED -> {}
    }

    if (cfg.requestCooldownSeconds() > 0 && !sender.hasPermission("zentpa.bypass.cooldown")) {
      requestCooldowns.start(senderId, Duration.ofSeconds(cfg.requestCooldownSeconds()));
    }

    messages.send(
        sender,
        direction == RequestDirection.TO_TARGET ? "request-sent" : "request-sent-here",
        MessagePlaceholder.unparsed("player", target.getName()),
        MessagePlaceholder.number("timeout", cfg.requestTimeoutSeconds()),
        MessagePlaceholder.unparsed("id", id));
    playSound(sender, "request-sent", cfg);

    if (targetPrefs.notificationsEnabled()) {
      sendToPlayer(
          targetId,
          p -> {
            messages.send(
                p,
                direction == RequestDirection.TO_TARGET
                    ? "request-received"
                    : "request-received-here",
                MessagePlaceholder.unparsed("sender", sender.getName()),
                MessagePlaceholder.unparsed("id", id),
                MessagePlaceholder.number("timeout", cfg.requestTimeoutSeconds()));
            playSound(p, "request-received", cfg);
          });
    }

    // Opt-in auto-accept (respects ignore list, world rules, and admin toggle).
    if (cfg.allowAutoAccept() && targetPrefs.autoAccept() && target.hasPermission("zentpa.auto")) {
      acceptRequest(targetId, id);
    }

    return Optional.of(pendingView);
  }

  @Override
  public List<TeleportRequestView> findIncoming(UUID targetId) {
    return store.incoming(targetId).stream().map(r -> r.toView(RequestStatus.PENDING)).toList();
  }

  @Override
  public List<TeleportRequestView> findOutgoing(UUID senderId) {
    return store.outgoing(senderId).stream().map(r -> r.toView(RequestStatus.PENDING)).toList();
  }

  @Override
  public boolean acceptRequest(UUID targetId, String selector) {
    Player target = Bukkit.getPlayer(targetId);
    if (target == null) {
      return false;
    }
    TpaRequest request = resolveIncoming(target, selector);
    if (request == null) {
      return false;
    }
    return acceptResolved(target, request);
  }

  private boolean acceptResolved(Player target, TpaRequest request) {
    Optional<RequestStore.Claim> maybeClaim = store.claim(request.id());
    if (maybeClaim.isEmpty()) {
      messages.send(target, "no-pending");
      return false;
    }
    RequestStore.Claim claim = maybeClaim.get();

    TeleportRequestAcceptEvent event =
        new TeleportRequestAcceptEvent(
            request.toView(RequestStatus.ACCEPTED), !zenLib.scheduler().isGlobalTickThread());
    Bukkit.getPluginManager().callEvent(event);
    if (event.isCancelled()) {
      store.finishClaim(claim, false);
      return false;
    }

    UUID teleporterId = request.teleporterId();
    UUID destinationOwnerId = request.destinationOwnerId();
    Player teleporter = Bukkit.getPlayer(teleporterId);
    Player destinationOwner = Bukkit.getPlayer(destinationOwnerId);
    if (teleporter == null || destinationOwner == null) {
      store.finishClaim(claim, true);
      messages.send(target, "sender-offline");
      return false;
    }

    Optional<Lease> maybeLease = operations.reserve(teleporterId);
    if (maybeLease.isEmpty()) {
      store.finishClaim(claim, false);
      messages.send(target, "teleport-already-pending");
      return false;
    }
    Lease lease = maybeLease.get();
    ZenTpaConfig cfg = configSupplier.get();

    // Capture immutable destination snapshot & run safety check on destination owner's entity
    // region!
    zenLib
        .scheduler()
        .runEntity(
            plugin,
            destinationOwner,
            () -> {
              Location dest = destinationOwner.getLocation().clone();
              if (cfg.safeDestinationCheck()
                  && !zenLib.teleports().isSafeStandingSpot(dest, cfg.unsafeBlocks(), true)) {
                store.finishClaim(claim, false);
                operations.finish(lease);
                sendToPlayer(target.getUniqueId(), p -> messages.send(p, "destination-unsafe"));
                return;
              }
              beginWarmupOnTeleporter(claim, lease, request, dest, cfg);
            },
            () -> {
              store.finishClaim(claim, true);
              operations.finish(lease);
              sendToPlayer(target.getUniqueId(), p -> messages.send(p, "sender-offline"));
            });
    return true;
  }

  private void beginWarmupOnTeleporter(
      RequestStore.Claim claim,
      Lease lease,
      TpaRequest request,
      Location destination,
      ZenTpaConfig cfg) {
    Player teleporter = Bukkit.getPlayer(lease.playerId());
    if (teleporter == null || !operations.isActive(lease)) {
      store.finishClaim(claim, false);
      operations.finish(lease);
      return;
    }

    zenLib
        .scheduler()
        .runEntity(
            plugin,
            teleporter,
            () -> {
              if (!operations.isActive(lease)) {
                store.finishClaim(claim, false);
                return;
              }
              if (!checkAffordability(teleporter, request, cfg)) {
                store.finishClaim(claim, false);
                operations.finish(lease);
                return;
              }
              if (!store.finishClaim(claim, true)) {
                operations.finish(lease);
                return;
              }

              // Notify both participants of acceptance.
              boolean here = request.direction() == RequestDirection.TO_SENDER;
              sendToPlayer(
                  request.senderId(),
                  p -> {
                    messages.send(
                        p,
                        here ? "request-accepted-here" : "request-accepted",
                        MessagePlaceholder.unparsed("player", request.targetName()));
                    playSound(p, "accepted", cfg);
                  });
              sendToPlayer(
                  request.targetId(),
                  p -> {
                    messages.send(
                        p,
                        here ? "request-accepted-here-target" : "request-accepted-target",
                        MessagePlaceholder.unparsed("player", request.senderName()));
                    playSound(p, "accepted", cfg);
                  });

              int warmup =
                  teleporter.hasPermission("zentpa.bypass.warmup") ? 0 : cfg.warmupSeconds();
              if (warmup <= 0) {
                executeTeleport(teleporter, lease, request, destination, cfg);
                return;
              }

              if (!operations.transition(
                  lease, TeleportState.PREPARING, TeleportState.WARMING_UP)) {
                operations.finish(lease);
                return;
              }
              warmupOrigins.put(teleporter.getUniqueId(), teleporter.getLocation().clone());
              messages.send(
                  teleporter, "teleport-warmup", MessagePlaceholder.number("seconds", warmup));
              showTitle(teleporter, "title-teleporting", "subtitle-teleporting", cfg);

              AtomicInteger remaining = new AtomicInteger(warmup);
              ScheduledTask task =
                  zenLib
                      .scheduler()
                      .runEntityRepeating(
                          plugin,
                          teleporter,
                          () -> {
                            if (!operations.isActive(lease)) {
                              cancelWarmupTask(lease);
                              return;
                            }
                            int left = remaining.decrementAndGet();
                            if (left <= 0) {
                              cancelWarmupTask(lease);
                              executeTeleport(teleporter, lease, request, destination, cfg);
                            } else {
                              if (cfg.actionBarCountdown()) {
                                teleporter.sendActionBar(
                                    messages.renderRaw(
                                        "teleport-countdown",
                                        MessagePlaceholder.number("seconds", left)));
                              } else {
                                messages.send(
                                    teleporter,
                                    "teleport-countdown",
                                    MessagePlaceholder.number("seconds", left));
                              }
                            }
                          },
                          () -> retireOperation(lease),
                          20L,
                          20L);
              warmupTasks.put(lease, task);
              if (!operations.isActive(lease)) {
                cancelWarmupTask(lease);
              }
            },
            () -> {
              store.finishClaim(claim, false);
              operations.finish(lease);
            });
  }

  private void executeTeleport(
      Player teleporter, Lease lease, TpaRequest request, Location destination, ZenTpaConfig cfg) {
    if (!operations.isActive(lease)) {
      return;
    }
    warmupOrigins.remove(teleporter.getUniqueId());
    if (!checkAffordability(teleporter, request, cfg)) {
      operations.finish(lease);
      return;
    }
    TeleportState expected =
        operations.state(teleporter.getUniqueId()).orElse(TeleportState.PREPARING);
    if (!operations.transition(lease, expected, TeleportState.EXECUTING)) {
      operations.finish(lease);
      return;
    }

    // Charge currency up front ONLY if we support safe refund on teleport failure; or charge on
    // arrival with explicit response check. Here we charge on departure and refund on failure!
    boolean chargedCurrency = false;
    double amountCharged = 0.0;
    Player payer = resolvePayer(teleporter, request, cfg);
    if (cfg.currencyCost() > 0.0 && shouldCharge(payer, cfg)) {
      Optional<EconomyProvider> econ = zenLib.economy().provider();
      if (econ.isEmpty()) {
        if (cfg.failClosedEconomy()) {
          messages.send(teleporter, "economy-unavailable");
          operations.finish(lease);
          return;
        }
      } else {
        EconomyResult res = econ.get().withdraw(payer, cfg.currencyCost());
        if (!res.isSuccess()) {
          messages.send(
              teleporter,
              "insufficient-currency",
              MessagePlaceholder.unparsed("amount", formatAmount(cfg.currencyCost())));
          operations.finish(lease);
          return;
        }
        chargedCurrency = true;
        amountCharged = cfg.currencyCost();
      }
    }

    final boolean finalCharged = chargedCurrency;
    final double finalAmount = amountCharged;
    final UUID payerId = payer.getUniqueId();

    zenLib
        .teleports()
        .teleportAsync(teleporter, destination)
        .whenComplete((success, error) ->
            zenLib
                .scheduler()
                .runEntity(
                    plugin,
                    teleporter,
                    () -> {
                      try {
                        if (error != null || !Boolean.TRUE.equals(success)) {
                          if (finalCharged && cfg.refundOnFailure()) {
                            refundCurrency(payerId, finalAmount);
                          }
                          messages.send(teleporter, "teleport-failed");
                          if (error != null) {
                            plugin
                                .getLogger()
                                .log(Level.WARNING, "ZenTPA async teleport failed", error);
                          }
                          return;
                        }
                        applyNonCurrencyCosts(teleporter, cfg);
                        applyArrivalEffects(teleporter, cfg);
                        if (cfg.teleportCooldownSeconds() > 0
                            && !teleporter.hasPermission("zentpa.bypass.cooldown")) {
                          teleportCooldowns.start(
                              teleporter.getUniqueId(),
                              Duration.ofSeconds(cfg.teleportCooldownSeconds()));
                        }
                        messages.send(teleporter, "teleport-success");
                        showTitle(teleporter, "title-success", "subtitle-success", cfg);
                        playSound(teleporter, "teleport", cfg);
                        Bukkit.getPluginManager()
                            .callEvent(
                                new TeleportRequestCompleteEvent(
                                    request.toView(RequestStatus.COMPLETED),
                                    !zenLib.scheduler().isGlobalTickThread()));
                      } finally {
                        operations.finish(lease);
                      }
                    },
                    () -> {
                      if (finalCharged && cfg.refundOnFailure()) {
                        refundCurrency(payerId, finalAmount);
                      }
                      operations.finish(lease);
                    }));
  }

  private void refundCurrency(UUID payerId, double amount) {
    zenLib
        .economy()
        .provider()
        .ifPresent(provider -> {
          EconomyResult refund = provider.deposit(Bukkit.getOfflinePlayer(payerId), amount);
          if (!refund.isSuccess()) {
            plugin
                .getLogger()
                .severe(
                    "Failed to refund "
                        + amount
                        + " to "
                        + payerId
                        + " after failed teleport: "
                        + refund.errorMessage());
          }
        });
  }

  private boolean checkAffordability(Player teleporter, TpaRequest request, ZenTpaConfig cfg) {
    if (shouldCharge(teleporter, cfg)) {
      if (cfg.hungerCost() > 0 && teleporter.getFoodLevel() < cfg.hungerCost()) {
        messages.send(
            teleporter,
            "insufficient-hunger",
            MessagePlaceholder.number("hunger", cfg.hungerCost()));
        return false;
      }
      if (cfg.xpCost() > 0 && teleporter.getLevel() < cfg.xpCost()) {
        messages.send(teleporter, "insufficient-xp", MessagePlaceholder.number("xp", cfg.xpCost()));
        return false;
      }
    }
    if (cfg.currencyCost() > 0.0) {
      Player payer = resolvePayer(teleporter, request, cfg);
      if (shouldCharge(payer, cfg)) {
        Optional<EconomyProvider> econ = zenLib.economy().provider();
        if (econ.isEmpty()) {
          if (cfg.failClosedEconomy()) {
            messages.send(teleporter, "economy-unavailable");
            return false;
          }
        } else if (!econ.get().has(payer, cfg.currencyCost())) {
          messages.send(
              teleporter,
              "insufficient-currency",
              MessagePlaceholder.unparsed("amount", formatAmount(cfg.currencyCost())));
          return false;
        }
      }
    }
    return true;
  }

  private boolean shouldCharge(Player player, ZenTpaConfig cfg) {
    return cfg.requireCosts() || !player.hasPermission("zentpa.bypass.cost");
  }

  private Player resolvePayer(Player teleporter, TpaRequest request, ZenTpaConfig cfg) {
    return switch (cfg.economyPayer()) {
      case TELEPORTER -> teleporter;
      case SENDER -> {
        Player p = Bukkit.getPlayer(request.senderId());
        yield p != null ? p : teleporter;
      }
      case TARGET -> {
        Player p = Bukkit.getPlayer(request.targetId());
        yield p != null ? p : teleporter;
      }
    };
  }

  private void applyNonCurrencyCosts(Player player, ZenTpaConfig cfg) {
    if (!shouldCharge(player, cfg)) {
      return;
    }
    if (cfg.hungerCost() > 0) {
      player.setFoodLevel(Math.max(0, player.getFoodLevel() - cfg.hungerCost()));
    }
    if (cfg.xpCost() > 0) {
      player.setLevel(Math.max(0, player.getLevel() - cfg.xpCost()));
    }
  }

  private void applyArrivalEffects(Player player, ZenTpaConfig cfg) {
    if (cfg.blindnessSeconds() > 0) {
      player.addPotionEffect(
          new PotionEffect(
              PotionEffectType.BLINDNESS, cfg.blindnessSeconds() * 20, 0, false, false));
    }
    if (cfg.nauseaSeconds() > 0) {
      player.addPotionEffect(
          new PotionEffect(PotionEffectType.NAUSEA, cfg.nauseaSeconds() * 20, 0, false, false));
    }
    if (cfg.invulnerabilitySeconds() > 0) {
      player.addPotionEffect(
          new PotionEffect(
              PotionEffectType.RESISTANCE, cfg.invulnerabilitySeconds() * 20, 4, false, false));
    }
    if (cfg.fireResistanceSeconds() > 0) {
      player.addPotionEffect(
          new PotionEffect(
              PotionEffectType.FIRE_RESISTANCE, cfg.fireResistanceSeconds() * 20, 0, false, false));
    }
  }

  @Override
  public boolean denyRequest(UUID targetId, String selector) {
    Player target = Bukkit.getPlayer(targetId);
    if (target == null) {
      return false;
    }
    TpaRequest request = resolveIncoming(target, selector);
    if (request == null || !store.remove(request.id())) {
      return false;
    }
    ZenTpaConfig cfg = configSupplier.get();
    messages.send(
        target,
        "request-denied-target",
        MessagePlaceholder.unparsed("player", request.senderName()));
    playSound(target, "denied", cfg);
    sendToPlayer(
        request.senderId(),
        p -> {
          messages.send(
              p, "request-denied", MessagePlaceholder.unparsed("player", request.targetName()));
          playSound(p, "denied", cfg);
        });
    Bukkit.getPluginManager()
        .callEvent(
            new TeleportRequestDenyEvent(
                request.toView(RequestStatus.DENIED), !zenLib.scheduler().isGlobalTickThread()));
    return true;
  }

  @Override
  public boolean cancelRequest(UUID senderId, String selector) {
    Player sender = Bukkit.getPlayer(senderId);
    if (sender == null) {
      return false;
    }
    List<TpaRequest> outgoing = store.outgoing(senderId);
    if (outgoing.isEmpty()) {
      messages.send(sender, "no-outgoing");
      return false;
    }
    TpaRequest match = selectRequest(outgoing, selector, true);
    if (match == null) {
      messages.send(sender, "no-outgoing");
      return false;
    }
    if (!store.remove(match.id())) {
      return false;
    }
    ZenTpaConfig cfg = configSupplier.get();
    messages.send(sender, "request-cancelled");
    playSound(sender, "cancelled", cfg);
    sendToPlayer(
        match.targetId(),
        p -> {
          messages.send(
              p,
              "request-cancelled-target",
              MessagePlaceholder.unparsed("player", match.senderName()));
          playSound(p, "cancelled", cfg);
        });
    Bukkit.getPluginManager()
        .callEvent(
            new TeleportRequestCancelEvent(
                match.toView(RequestStatus.CANCELLED), !zenLib.scheduler().isGlobalTickThread()));
    return true;
  }

  @Override
  public PlayerPreferencesView getPreferences(UUID playerId) {
    return preferences.get(playerId).toView();
  }

  public void handleMovement(Player player, Location to) {
    ZenTpaConfig cfg = configSupplier.get();
    if (!cfg.cancelOnMove()) {
      return;
    }
    Location origin = warmupOrigins.get(player.getUniqueId());
    if (origin == null || !origin.getWorld().equals(to.getWorld())) {
      return;
    }
    double tol = cfg.movementTolerance();
    if (origin.distanceSquared(to) > tol * tol) {
      cancelWarmup(player, "teleport-cancelled");
    }
  }

  public void handleDamage(Player player) {
    if (configSupplier.get().cancelOnDamage()) {
      cancelWarmup(player, "teleport-cancelled-damage");
    }
  }

  public void handleDeath(Player player) {
    if (configSupplier.get().cancelOnDeath()) {
      cancelWarmup(player, "teleport-cancelled-death");
    }
  }

  public void handleQuit(UUID playerId) {
    operations.findLease(playerId).ifPresent(this::retireOperation);
    for (TpaRequest req : store.removeAllForPlayer(playerId)) {
      if (req.senderId().equals(playerId)) {
        sendToPlayer(
            req.targetId(),
            p ->
                messages.send(
                    p,
                    "request-cancelled-target",
                    MessagePlaceholder.unparsed("player", req.senderName())));
      } else {
        sendToPlayer(
            req.senderId(),
            p ->
                messages.send(
                    p, "request-expired", MessagePlaceholder.unparsed("player", req.targetName())));
      }
    }
  }

  public long cooldownRemainingSeconds(UUID playerId) {
    return Math.max(
        requestCooldowns.remainingSeconds(playerId), teleportCooldowns.remainingSeconds(playerId));
  }

  public int incomingCount(UUID playerId) {
    return store.incomingCount(playerId);
  }

  public int outgoingCount(UUID playerId) {
    return store.outgoingCount(playerId);
  }

  public int activeOperationsCount() {
    return operations.activeCount();
  }

  public int totalPendingRequests() {
    return store.totalPending();
  }

  private void cancelWarmup(Player player, String messageKey) {
    Optional<Lease> maybeLease = operations.findLease(player.getUniqueId());
    if (maybeLease.isEmpty()) {
      return;
    }
    Lease lease = maybeLease.get();
    if (operations.state(player.getUniqueId()).orElse(null) != TeleportState.WARMING_UP) {
      return;
    }
    retireOperation(lease);
    ZenTpaConfig cfg = configSupplier.get();
    messages.send(player, messageKey);
    showTitle(player, "title-cancelled", "subtitle-cancelled", cfg);
    playSound(player, "cancelled", cfg);
  }

  private void retireOperation(Lease lease) {
    operations.finish(lease);
    warmupOrigins.remove(lease.playerId());
    cancelWarmupTask(lease);
  }

  private void cancelWarmupTask(Lease lease) {
    ScheduledTask task = warmupTasks.remove(lease);
    if (task != null) {
      task.cancel();
    }
  }

  private TpaRequest resolveIncoming(Player target, String selector) {
    List<TpaRequest> incoming = store.incoming(target.getUniqueId());
    if (incoming.isEmpty()) {
      messages.send(target, "no-pending");
      return null;
    }
    if (selector == null || selector.isBlank()) {
      if (incoming.size() == 1) {
        return incoming.getFirst();
      }
      messages.send(target, "multiple-pending");
      return null;
    }
    TpaRequest match = selectRequest(incoming, selector, false);
    if (match == null) {
      messages.send(target, "no-pending-from", MessagePlaceholder.unparsed("player", selector));
    }
    return match;
  }

  private static TpaRequest selectRequest(
      List<TpaRequest> list, String selector, boolean outgoing) {
    if (selector == null || selector.isBlank()) {
      return list.getFirst();
    }
    // Exact request ID match takes priority so clickable chat buttons are always unambiguous!
    for (TpaRequest r : list) {
      if (r.id().equalsIgnoreCase(selector)) {
        return r;
      }
    }
    for (TpaRequest r : list) {
      String name = outgoing ? r.targetName() : r.senderName();
      if (name.equalsIgnoreCase(selector)) {
        return r;
      }
    }
    return null;
  }

  private void notifyExpired(TpaRequest req) {
    ZenTpaConfig cfg = configSupplier.get();
    sendToPlayer(
        req.senderId(),
        p -> {
          messages.send(
              p, "request-expired", MessagePlaceholder.unparsed("player", req.targetName()));
          playSound(p, "cancelled", cfg);
        });
    sendToPlayer(
        req.targetId(),
        p ->
            messages.send(
                p,
                "request-expired-target",
                MessagePlaceholder.unparsed("player", req.senderName())));
    Bukkit.getPluginManager()
        .callEvent(
            new TeleportRequestExpireEvent(
                req.toView(RequestStatus.EXPIRED), !zenLib.scheduler().isGlobalTickThread()));
  }

  private void sendToPlayer(UUID playerId, java.util.function.Consumer<Player> action) {
    Player player = Bukkit.getPlayer(playerId);
    if (player == null) {
      return;
    }
    zenLib.scheduler().runEntity(plugin, player, () -> action.accept(player), () -> {});
  }

  private void showTitle(Player player, String titleKey, String subtitleKey, ZenTpaConfig cfg) {
    if (!cfg.enableTitles()) {
      return;
    }
    Component title = messages.renderRaw(titleKey);
    Component subtitle = messages.renderRaw(subtitleKey);
    Title.Times times =
        Title.Times.times(
            Duration.ofMillis(cfg.titleFadeInTicks() * 50L),
            Duration.ofMillis(cfg.titleStayTicks() * 50L),
            Duration.ofMillis(cfg.titleFadeOutTicks() * 50L));
    player.showTitle(Title.title(title, subtitle, times));
  }

  private void playSound(Player player, String key, ZenTpaConfig cfg) {
    if (!cfg.enableSounds()) {
      return;
    }
    String sound = cfg.sounds().get(key);
    if (sound != null && !sound.isBlank()) {
      zenLib.teleports().playSound(player, sound, 1.0f, 1.0f);
    }
  }

  private static String formatAmount(double amount) {
    return String.format(Locale.ROOT, "%.2f", amount);
  }

  @Override
  public void close() {
    if (expirySweepTask != null) {
      expirySweepTask.cancel();
      expirySweepTask = null;
    }
    store.close();
    for (Lease lease : operations.closeAll()) {
      cancelWarmupTask(lease);
    }
    warmupOrigins.clear();
  }
}
