package com.zenstudios.zentpa.paper;

import com.zenstudios.zentpa.api.RequestDirection;
import com.zenstudios.zentpa.api.TeleportRequestView;
import com.zenstudios.zentpa.application.TpaService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Focused, optional inventory GUI for viewing and acting on pending TPA requests. */
public final class RequestGui {

  public static final class Holder implements InventoryHolder {
    private final Map<Integer, SlotAction> actions = new HashMap<>();
    private Inventory inventory;

    @Override
    public Inventory getInventory() {
      return inventory;
    }

    SlotAction actionAt(int slot) {
      return actions.get(slot);
    }
  }

  private record SlotAction(String requestId, boolean incoming) {}

  private final TpaService service;

  public RequestGui(TpaService service) {
    this.service = service;
  }

  public void open(Player player) {
    List<TeleportRequestView> incoming = service.findIncoming(player.getUniqueId());
    List<TeleportRequestView> outgoing = service.findOutgoing(player.getUniqueId());
    int total = incoming.size() + outgoing.size();
    int size = Math.min(54, Math.max(9, ((total + 8) / 9) * 9));

    Holder holder = new Holder();
    Inventory inv =
        Bukkit.createInventory(
            holder, size, Component.text("TPA Requests", NamedTextColor.LIGHT_PURPLE));
    holder.inventory = inv;

    int slot = 0;
    for (TeleportRequestView req : incoming) {
      if (slot >= size) {
        break;
      }
      ItemStack item = new ItemStack(Material.ENDER_PEARL);
      ItemMeta meta = item.getItemMeta();
      meta.displayName(
          Component.text(
              req.senderName()
                  + (req.direction() == RequestDirection.TO_TARGET ? " -> You" : " <- You"),
              NamedTextColor.GREEN));
      meta.lore(
          List.of(
              Component.text("Left-click to Accept", NamedTextColor.GREEN),
              Component.text("Right-click to Deny", NamedTextColor.RED)));
      item.setItemMeta(meta);
      inv.setItem(slot, item);
      holder.actions.put(slot, new SlotAction(req.id(), true));
      slot++;
    }

    for (TeleportRequestView req : outgoing) {
      if (slot >= size) {
        break;
      }
      ItemStack item = new ItemStack(Material.ENDER_EYE);
      ItemMeta meta = item.getItemMeta();
      meta.displayName(Component.text("Outgoing -> " + req.targetName(), NamedTextColor.YELLOW));
      meta.lore(List.of(Component.text("Click to Cancel", NamedTextColor.RED)));
      item.setItemMeta(meta);
      inv.setItem(slot, item);
      holder.actions.put(slot, new SlotAction(req.id(), false));
      slot++;
    }

    player.openInventory(inv);
  }

  public void handleClick(Player player, Holder holder, int slot, ClickType click) {
    SlotAction action = holder.actionAt(slot);
    if (action == null) {
      return;
    }
    player.closeInventory();
    if (action.incoming()) {
      if (click.isRightClick()) {
        service.denyRequest(player.getUniqueId(), action.requestId());
      } else {
        service.acceptRequest(player.getUniqueId(), action.requestId());
      }
    } else {
      service.cancelRequest(player.getUniqueId(), action.requestId());
    }
  }
}
