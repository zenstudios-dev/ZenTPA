package com.zenstudios.zentpa.api.event;

import com.zenstudios.zentpa.api.TeleportRequestView;
import java.util.Objects;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Fired before a new teleportation request is stored and delivered. */
public final class TeleportRequestCreateEvent extends Event implements Cancellable {

  private static final HandlerList HANDLERS = new HandlerList();

  private final TeleportRequestView request;
  private boolean cancelled;

  public TeleportRequestCreateEvent(TeleportRequestView request, boolean async) {
    super(async);
    this.request = Objects.requireNonNull(request, "request");
  }

  public TeleportRequestView getRequest() {
    return request;
  }

  @Override
  public boolean isCancelled() {
    return cancelled;
  }

  @Override
  public void setCancelled(boolean cancel) {
    this.cancelled = cancel;
  }

  @Override
  public HandlerList getHandlers() {
    return HANDLERS;
  }

  public static HandlerList getHandlerList() {
    return HANDLERS;
  }
}
