package me.maybeizen.ZenTPA.listener;

import me.maybeizen.ZenTPA.config.ConfigManager;
import me.maybeizen.ZenTPA.manager.TeleportExecutor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;

public class PlayerMoveListener implements Listener {

    private final ConfigManager configManager;
    private final TeleportExecutor teleportExecutor;

    public PlayerMoveListener(ConfigManager configManager, TeleportExecutor teleportExecutor) {
        this.configManager = configManager;
        this.teleportExecutor = teleportExecutor;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!configManager.isCancelOnMove()) return;

        var from = event.getFrom();
        var to   = event.getTo();
        if (to == null) return;

        if (from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()) {
            return;
        }

        var player = event.getPlayer();
        if (teleportExecutor.hasPendingWarmup(player.getUniqueId())) {
            teleportExecutor.cancelWarmup(player);
        }
    }
}
