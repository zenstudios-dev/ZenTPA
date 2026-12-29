package com.zenstudios.zentpa.api;

/** Direction of a player-to-player teleportation request. */
public enum RequestDirection {
  /** The sender wants to teleport to the target ({@code /tpa}). */
  TO_TARGET,
  /** The sender wants the target to teleport to the sender ({@code /tpahere}). */
  TO_SENDER
}
