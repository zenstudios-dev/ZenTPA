package me.maybeizen.zentpa.integration;

import java.util.Objects;
import java.util.UUID;
import me.maybeizen.zentpa.application.port.EconomyBridge;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;

final class VaultBridge implements EconomyBridge {
  private final Economy economy;

  private VaultBridge(Economy economy) {
    this.economy = economy;
  }

  static EconomyBridge discover() {
    var registration = Bukkit.getServicesManager().getRegistration(Economy.class);
    return registration == null ? null : new VaultBridge(registration.getProvider());
  }

  @Override
  public boolean has(UUID player, double amount) {
    return economy.has(Objects.requireNonNull(Bukkit.getPlayer(player)), amount);
  }

  @Override
  public boolean withdraw(UUID player, double amount) {
    return economy
        .withdrawPlayer(Objects.requireNonNull(Bukkit.getPlayer(player)), amount)
        .transactionSuccess();
  }
}
