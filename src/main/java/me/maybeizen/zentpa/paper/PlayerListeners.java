package me.maybeizen.zentpa.paper;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import me.maybeizen.zentpa.application.RequestService;
import me.maybeizen.zentpa.application.TeleportWorkflow;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class PlayerListeners implements Listener {
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final Configuration config;

  private final TeleportWorkflow teleports;
  private final RequestService requests;

  public PlayerListeners(
      Configuration config, TeleportWorkflow teleports, RequestService requests) {
    this.config = config;
    this.teleports = teleports;
    this.requests = requests;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void move(PlayerMoveEvent event) {
    if (!config.settings().cancelOnMove() || event.getTo() == null) return;
    var from = event.getFrom();
    var to = event.getTo();
    if (from.getBlockX() != to.getBlockX()
        || from.getBlockY() != to.getBlockY()
        || from.getBlockZ() != to.getBlockZ())
      teleports.cancelMovement(event.getPlayer().getUniqueId());
  }

  @EventHandler
  public void quit(PlayerQuitEvent event) {
    requests.handlePlayerQuit(PaperPlayers.reference(event.getPlayer()));
  }
}
