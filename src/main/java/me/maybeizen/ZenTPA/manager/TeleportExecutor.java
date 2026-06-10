package me.maybeizen.ZenTPA.manager;

import me.maybeizen.ZenTPA.ZenTPA;
import me.maybeizen.ZenTPA.config.ConfigManager;
import me.maybeizen.ZenTPA.config.MessageManager;
import me.maybeizen.ZenTPA.util.VersionAdapter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TeleportExecutor {

    private final ZenTPA plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final CostManager costManager;

    private final ConcurrentHashMap<UUID, BukkitTask> pendingWarmups = new ConcurrentHashMap<>();

    public TeleportExecutor(ZenTPA plugin, ConfigManager configManager,
                            MessageManager messageManager, CostManager costManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.costManager = costManager;
    }

    public boolean hasPendingWarmup(UUID uuid) {
        return pendingWarmups.containsKey(uuid);
    }

    public void cancelWarmup(Player player) {
        BukkitTask task = pendingWarmups.remove(player.getUniqueId());
        if (task != null) {
            task.cancel();
            if (player.isOnline()) {
                messageManager.send(player, "teleport-cancelled");
                showCancelTitle(player);
                if (configManager.isEnableSounds()) {
                    VersionAdapter.playSound(player, configManager.getSound("cancelled"));
                }
            }
        }
    }

    public void cancelWarmupSilent(UUID uuid) {
        BukkitTask task = pendingWarmups.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    public void cancelAllWarmups() {
        pendingWarmups.values().forEach(BukkitTask::cancel);
        pendingWarmups.clear();
    }

    public void warmupAndTeleport(Player teleporter, Location destination) {
        int warmup = configManager.getWarmupSeconds();

        if (warmup <= 0) {
            doTeleport(teleporter, destination);
            return;
        }

        messageManager.send(teleporter, "teleport-warmup",
                Map.of("seconds", String.valueOf(warmup)));
        showTeleportingTitle(teleporter);

        int[] secondsLeft = {warmup};
        BukkitTask[] holder = new BukkitTask[1];

        holder[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!teleporter.isOnline()) {
                holder[0].cancel();
                pendingWarmups.remove(teleporter.getUniqueId());
                return;
            }

            secondsLeft[0]--;

            if (secondsLeft[0] <= 0) {
                holder[0].cancel();
                pendingWarmups.remove(teleporter.getUniqueId());
                doTeleport(teleporter, destination);
            } else {
                messageManager.send(teleporter, "teleport-countdown",
                        Map.of("seconds", String.valueOf(secondsLeft[0])));
            }
        }, 20L, 20L);

        pendingWarmups.put(teleporter.getUniqueId(), holder[0]);
    }

    private void doTeleport(Player teleporter, Location destination) {
        teleporter.teleportAsync(destination).thenAccept(success -> {
            if (success) {
                costManager.applyCosts(teleporter);
                applyPostTeleportEffects(teleporter);
                messageManager.send(teleporter, "teleport-success");
                showSuccessTitle(teleporter);
                if (configManager.isEnableSounds()) {
                    VersionAdapter.playSound(teleporter, configManager.getSound("teleport"));
                }
            }
        });
    }

    private void applyPostTeleportEffects(Player player) {
        int blindness = configManager.getBlindnessDuration();
        if (blindness > 0) {
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.BLINDNESS, blindness * 20, 0, false, false, false));
        }

        int nausea = configManager.getNauseaDuration();
        if (nausea > 0) {
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.NAUSEA, nausea * 20, 0, false, false, false));
        }

        int invulnerability = configManager.getInvulnerabilitySeconds();
        if (invulnerability > 0) {
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.RESISTANCE, invulnerability * 20, 255, false, false, false));
        }

        int fireResistance = configManager.getFireResistanceSeconds();
        if (fireResistance > 0) {
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.FIRE_RESISTANCE, fireResistance * 20, 0, false, false, false));
        }
    }

    private void showTeleportingTitle(Player player) {
        if (!configManager.isEnableTitles()) return;
        Component title = messageManager.getComponent("title-teleporting");
        Component sub   = messageManager.getComponent("subtitle-teleporting");
        player.showTitle(Title.title(title, sub, Title.Times.times(
                Ticks.duration(configManager.getTitleFadeIn()),
                Ticks.duration(configManager.getTitleStay()),
                Ticks.duration(configManager.getTitleFadeOut()))));
    }

    private void showSuccessTitle(Player player) {
        if (!configManager.isEnableTitles()) return;
        Component title = messageManager.getComponent("title-success");
        Component sub   = messageManager.getComponent("subtitle-success");
        player.showTitle(Title.title(title, sub, Title.Times.times(
                Ticks.duration(configManager.getTitleFadeIn()),
                Ticks.duration(configManager.getTitleStay()),
                Ticks.duration(configManager.getTitleFadeOut()))));
    }

    private void showCancelTitle(Player player) {
        if (!configManager.isEnableTitles()) return;
        Component title = messageManager.getComponent("title-cancelled");
        Component sub   = messageManager.getComponent("subtitle-cancelled");
        player.showTitle(Title.title(title, sub, Title.Times.times(
                Ticks.duration(configManager.getTitleFadeIn()),
                Ticks.duration(configManager.getTitleStay()),
                Ticks.duration(configManager.getTitleFadeOut()))));
    }
}
