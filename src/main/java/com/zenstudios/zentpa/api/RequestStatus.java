package com.zenstudios.zentpa.api;

/** Explicit lifecycle states of a teleportation request. */
public enum RequestStatus {
  PENDING,
  ACCEPTED,
  DENIED,
  CANCELLED,
  EXPIRED,
  COMPLETED,
  FAILED
}
