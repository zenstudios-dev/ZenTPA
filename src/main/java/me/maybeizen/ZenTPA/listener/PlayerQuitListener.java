package me.maybeizen.ZenTPA.listener;

import me.maybeizen.ZenTPA.manager.RequestManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public class PlayerQuitListener implements Listener {

    private final RequestManager requestManager;

    public PlayerQuitListener(RequestManager requestManager) {
        this.requestManager = requestManager;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        requestManager.handlePlayerQuit(event.getPlayer());
    }
}
