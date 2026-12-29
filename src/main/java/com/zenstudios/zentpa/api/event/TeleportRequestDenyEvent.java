package com.zenstudios.zentpa.api.event;

import com.zenstudios.zentpa.api.TeleportRequestView;
import java.util.Objects;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Fired when a pending teleportation request is denied by the recipient. */
public final class TeleportRequestDenyEvent extends Event {

  private static final HandlerList HANDLERS = new HandlerList();
  private final TeleportRequestView request;

  public TeleportRequestDenyEvent(TeleportRequestView request, boolean async) {
    super(async);
    this.request = Objects.requireNonNull(request, "request");
  }

  public TeleportRequestView getRequest() {
    return request;
  }

  @Override
  public HandlerList getHandlers() {
    return HANDLERS;
  }

  public static HandlerList getHandlerList() {
    return HANDLERS;
  }
}
