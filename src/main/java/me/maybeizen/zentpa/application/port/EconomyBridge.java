package me.maybeizen.zentpa.application.port;

import java.util.UUID;

public interface EconomyBridge {
  boolean has(UUID player, double amount);

  boolean withdraw(UUID player, double amount);
}
