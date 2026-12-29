package com.zenstudios.zentpa.paper;

import com.zenstudios.zentpa.application.TpaService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Paper event listener forwarding lifecycle and cancellation events to {@link TpaService}. */
public final class ZenTpaListeners implements Listener {

  private final TpaService service;
  private final RequestGui gui;

  public ZenTpaListeners(TpaService service, RequestGui gui) {
    this.service = service;
    this.gui = gui;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onMove(PlayerMoveEvent event) {
    if (event.getTo() == null) {
      return;
    }
    if (event.getFrom().getX() == event.getTo().getX()
        && event.getFrom().getY() == event.getTo().getY()
        && event.getFrom().getZ() == event.getTo().getZ()) {
      return;
    }
    service.handleMovement(event.getPlayer(), event.getTo());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onDamage(EntityDamageEvent event) {
    if (event.getEntity() instanceof Player player) {
      service.handleDamage(player);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onDeath(PlayerDeathEvent event) {
    service.handleDeath(event.getEntity());
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    service.handleQuit(event.getPlayer().getUniqueId());
  }

  @EventHandler
  public void onInventoryClick(InventoryClickEvent event) {
    if (!(event.getInventory().getHolder() instanceof RequestGui.Holder holder)) {
      return;
    }
    event.setCancelled(true);
    if (event.getWhoClicked() instanceof Player player) {
      gui.handleClick(player, holder, event.getRawSlot(), event.getClick());
    }
  }
}
