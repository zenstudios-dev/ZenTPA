package me.maybeizen.ZenTPA.manager;

import me.maybeizen.ZenTPA.ZenTPA;
import me.maybeizen.ZenTPA.config.ConfigManager;
import me.maybeizen.ZenTPA.config.MessageManager;
import me.maybeizen.ZenTPA.database.RequestRepository;
import me.maybeizen.ZenTPA.model.RequestType;
import me.maybeizen.ZenTPA.model.TpaRequest;
import me.maybeizen.ZenTPA.util.VersionAdapter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class RequestManager {

    private final ZenTPA plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final CooldownManager cooldownManager;
    private final CostManager costManager;
    private final ToggleManager toggleManager;
    private final TeleportExecutor teleportExecutor;
    private final RequestRepository repository;

    private final ConcurrentHashMap<UUID, List<TpaRequest>> incomingByTarget = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, TpaRequest> outgoingBySender = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, BukkitTask> expiryTasks = new ConcurrentHashMap<>();

    public RequestManager(ZenTPA plugin,
                          ConfigManager configManager,
                          MessageManager messageManager,
                          CooldownManager cooldownManager,
                          CostManager costManager,
                          ToggleManager toggleManager,
                          TeleportExecutor teleportExecutor,
                          RequestRepository repository) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.cooldownManager = cooldownManager;
        this.costManager = costManager;
        this.toggleManager = toggleManager;
        this.teleportExecutor = teleportExecutor;
        this.repository = repository;
    }

    public void loadFromDatabase(List<TpaRequest> requests) {
        long now = System.currentTimeMillis();
        for (TpaRequest req : requests) {
            long remainingMs = req.expiresAt() - now;
            if (remainingMs <= 0) continue;
            addToCache(req);
            scheduleExpiry(req, remainingMs);
        }
    }

    public void send(Player sender, Player target, RequestType type) {
        UUID senderId = sender.getUniqueId();
        UUID targetId = target.getUniqueId();

        if (senderId.equals(targetId)) {
            messageManager.send(sender, "cannot-target-self");
            return;
        }

        if (!toggleManager.isAccepting(targetId)) {
            messageManager.send(sender, "target-not-accepting",
                    Map.of("player", target.getName()));
            return;
        }

        if (outgoingBySender.containsKey(senderId)) {
            messageManager.send(sender, "already-sent");
            return;
        }

        if (!sender.hasPermission("zentpa.bypass.cooldown") &&
                cooldownManager.isOnCooldown(senderId)) {
            messageManager.send(sender, "cooldown",
                    Map.of("time", String.valueOf(cooldownManager.getRemainingSeconds(senderId))));
            return;
        }

        if (!configManager.isAllowMultipleIncoming()) {
            List<TpaRequest> existing = incomingByTarget.get(targetId);
            if (existing != null && !existing.isEmpty()) {
                messageManager.send(sender, "target-has-pending",
                        Map.of("player", target.getName()));
                return;
            }
        }

        long now = System.currentTimeMillis();
        long expiresAt = now + (configManager.getRequestTimeout() * 1000L);
        TpaRequest request = new TpaRequest(
                UUID.randomUUID().toString(),
                senderId, sender.getName(),
                targetId, target.getName(),
                type, now, expiresAt
        );

        addToCache(request);
        repository.insertRequest(request);

        cooldownManager.setCooldown(senderId);

        scheduleExpiry(request, configManager.getRequestTimeout() * 1000L);

        String timeout = String.valueOf(configManager.getRequestTimeout());
        if (type == RequestType.TPA) {
            messageManager.send(sender, "request-sent",
                    Map.of("player", target.getName(), "timeout", timeout));
            messageManager.send(target, "request-received",
                    Map.of("sender", sender.getName()));
        } else {
            messageManager.send(sender, "request-sent-here",
                    Map.of("player", target.getName(), "timeout", timeout));
            messageManager.send(target, "request-received-here",
                    Map.of("sender", sender.getName()));
        }

        if (configManager.isEnableSounds()) {
            VersionAdapter.playSound(sender, configManager.getSound("request-sent"));
            VersionAdapter.playSound(target, configManager.getSound("request-received"));
        }
    }

    public void accept(Player target, String senderName) {
        TpaRequest request = resolveIncoming(target, senderName);
        if (request == null) return;

        Player sender = Bukkit.getPlayer(request.senderId());
        if (sender == null || !sender.isOnline()) {
            removeFromCache(request);
            repository.deleteRequest(request.id());
            cancelExpiryTask(request.id());
            messageManager.send(target, "sender-offline");
            return;
        }

        Player teleporter;
        Player destination;
        if (request.type() == RequestType.TPA) {
            teleporter  = sender;
            destination = target;
        } else {
            teleporter  = target;
            destination = sender;
        }

        CostManager.CostResult costResult = costManager.canAfford(teleporter);
        if (costResult != CostManager.CostResult.SUCCESS) {
            sendCostMessage(teleporter, costResult);
            if (!teleporter.equals(target)) {
                messageManager.send(target, "no-permission");
            }
            return;
        }

        removeFromCache(request);
        repository.deleteRequest(request.id());
        cancelExpiryTask(request.id());

        var destLocation = destination.getLocation().clone();

        if (request.type() == RequestType.TPA) {
            messageManager.send(sender, "request-accepted",
                    Map.of("player", target.getName()));
            messageManager.send(target, "request-accepted-target",
                    Map.of("player", sender.getName()));
        } else {
            messageManager.send(sender, "request-accepted-here",
                    Map.of("player", target.getName()));
            messageManager.send(target, "request-accepted-here-target",
                    Map.of("player", sender.getName()));
        }

        if (configManager.isEnableSounds()) {
            VersionAdapter.playSound(sender, configManager.getSound("accepted"));
            VersionAdapter.playSound(target, configManager.getSound("accepted"));
        }

        teleportExecutor.warmupAndTeleport(teleporter, destLocation);
    }

    public void deny(Player target, String senderName) {
        TpaRequest request = resolveIncoming(target, senderName);
        if (request == null) return;

        removeFromCache(request);
        repository.deleteRequest(request.id());
        cancelExpiryTask(request.id());

        messageManager.send(target, "request-denied-target",
                Map.of("player", request.senderName()));

        Player sender = Bukkit.getPlayer(request.senderId());
        if (sender != null) {
            messageManager.send(sender, "request-denied",
                    Map.of("player", target.getName()));
            if (configManager.isEnableSounds()) {
                VersionAdapter.playSound(sender, configManager.getSound("denied"));
            }
        }

        if (configManager.isEnableSounds()) {
            VersionAdapter.playSound(target, configManager.getSound("denied"));
        }
    }

    public void cancel(Player sender) {
        TpaRequest request = outgoingBySender.get(sender.getUniqueId());
        if (request == null) {
            messageManager.send(sender, "no-outgoing");
            return;
        }

        removeFromCache(request);
        repository.deleteRequest(request.id());
        cancelExpiryTask(request.id());

        messageManager.send(sender, "request-cancelled");
        if (configManager.isEnableSounds()) {
            VersionAdapter.playSound(sender, configManager.getSound("cancelled"));
        }

        Player target = Bukkit.getPlayer(request.targetId());
        if (target != null) {
            messageManager.send(target, "request-cancelled-target",
                    Map.of("player", sender.getName()));
            if (configManager.isEnableSounds()) {
                VersionAdapter.playSound(target, configManager.getSound("cancelled"));
            }
        }
    }

    public void list(Player player) {
        List<TpaRequest> incoming = incomingByTarget.getOrDefault(
                player.getUniqueId(), Collections.emptyList());
        TpaRequest outgoing = outgoingBySender.get(player.getUniqueId());

        if (incoming.isEmpty() && outgoing == null) {
            messageManager.send(player, "list-empty");
            return;
        }

        messageManager.send(player, "list-header");

        for (TpaRequest req : incoming) {
            String entryKey = req.type() == RequestType.TPA
                    ? "list-entry-incoming"
                    : "list-entry-incoming-here";
            messageManager.sendRaw(player, entryKey, Map.of("sender", req.senderName()));
        }

        if (outgoing != null) {
            messageManager.sendRaw(player, "list-entry-outgoing",
                    Map.of("target", outgoing.targetName()));
        }

        messageManager.send(player, "list-footer");
    }

    public boolean toggle(Player player) {
        return toggleManager.toggle(player.getUniqueId());
    }

    public void handlePlayerQuit(Player player) {
        UUID uuid = player.getUniqueId();

        teleportExecutor.cancelWarmupSilent(uuid);

        TpaRequest outgoing = outgoingBySender.get(uuid);
        if (outgoing != null) {
            outgoingBySender.remove(uuid);
            cancelExpiryTask(outgoing.id());

            List<TpaRequest> targetList = incomingByTarget.get(outgoing.targetId());
            if (targetList != null) {
                targetList.removeIf(r -> r.id().equals(outgoing.id()));
                if (targetList.isEmpty()) incomingByTarget.remove(outgoing.targetId());
            }
            repository.deleteRequest(outgoing.id());

            Player target = Bukkit.getPlayer(outgoing.targetId());
            if (target != null) {
                messageManager.send(target, "request-cancelled-target",
                        Map.of("player", player.getName()));
            }
        }

        List<TpaRequest> incoming = incomingByTarget.remove(uuid);
        if (incoming != null) {
            for (TpaRequest req : incoming) {
                cancelExpiryTask(req.id());
                outgoingBySender.remove(req.senderId());
                repository.deleteRequest(req.id());

                Player sender = Bukkit.getPlayer(req.senderId());
                if (sender != null) {
                    messageManager.send(sender, "request-expired",
                            Map.of("player", player.getName()));
                }
            }
        }
    }

    public void cancelAll() {
        expiryTasks.values().forEach(BukkitTask::cancel);
        expiryTasks.clear();
        teleportExecutor.cancelAllWarmups();
    }

    public int getIncomingCount(UUID uuid) {
        List<TpaRequest> list = incomingByTarget.get(uuid);
        return list == null ? 0 : list.size();
    }

    public boolean hasOutgoing(UUID uuid) {
        return outgoingBySender.containsKey(uuid);
    }

    private TpaRequest resolveIncoming(Player target, String senderName) {
        List<TpaRequest> incoming = incomingByTarget.get(target.getUniqueId());
        if (incoming == null || incoming.isEmpty()) {
            messageManager.send(target, "no-pending");
            return null;
        }

        if (senderName == null) {
            if (incoming.size() > 1) {
                messageManager.send(target, "multiple-pending");
                return null;
            }
            return incoming.get(0);
        }

        return incoming.stream()
                .filter(r -> r.senderName().equalsIgnoreCase(senderName))
                .findFirst()
                .orElseGet(() -> {
                    messageManager.send(target, "no-pending-from",
                            Map.of("player", senderName));
                    return null;
                });
    }

    private void addToCache(TpaRequest request) {
        incomingByTarget
                .computeIfAbsent(request.targetId(), k -> new ArrayList<>())
                .add(request);
        outgoingBySender.put(request.senderId(), request);
    }

    private void removeFromCache(TpaRequest request) {
        List<TpaRequest> list = incomingByTarget.get(request.targetId());
        if (list != null) {
            list.removeIf(r -> r.id().equals(request.id()));
            if (list.isEmpty()) incomingByTarget.remove(request.targetId());
        }
        outgoingBySender.remove(request.senderId());
    }

    private void scheduleExpiry(TpaRequest request, long delayMs) {
        long delayTicks = Math.max(1L, delayMs / 50L);
        BukkitTask task = plugin.getServer().getScheduler()
                .runTaskLater(plugin, () -> expire(request), delayTicks);
        expiryTasks.put(request.id(), task);
    }

    private void cancelExpiryTask(String requestId) {
        BukkitTask task = expiryTasks.remove(requestId);
        if (task != null) task.cancel();
    }

    private void expire(TpaRequest request) {
        if (!outgoingBySender.containsKey(request.senderId())) return;

        removeFromCache(request);
        repository.deleteRequest(request.id());
        expiryTasks.remove(request.id());

        Player sender = Bukkit.getPlayer(request.senderId());
        if (sender != null) {
            messageManager.send(sender, "request-expired",
                    Map.of("player", request.targetName()));
            if (configManager.isEnableSounds()) {
                VersionAdapter.playSound(sender, configManager.getSound("cancelled"));
            }
        }

        Player target = Bukkit.getPlayer(request.targetId());
        if (target != null) {
            messageManager.send(target, "request-expired-target",
                    Map.of("player", request.senderName()));
        }
    }

    private void sendCostMessage(Player player, CostManager.CostResult result) {
        switch (result) {
            case INSUFFICIENT_HUNGER ->
                    messageManager.send(player, "insufficient-hunger",
                            Map.of("hunger", String.valueOf(configManager.getHungerCost())));
            case INSUFFICIENT_XP ->
                    messageManager.send(player, "insufficient-xp",
                            Map.of("xp", String.valueOf(configManager.getXpCost())));
            case INSUFFICIENT_CURRENCY ->
                    messageManager.send(player, "insufficient-currency",
                            Map.of("amount", String.format("%.2f", configManager.getCurrencyCost())));
            default -> {}
        }
    }
}
