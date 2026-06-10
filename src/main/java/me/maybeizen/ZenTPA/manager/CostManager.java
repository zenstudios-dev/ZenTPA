package me.maybeizen.ZenTPA.manager;

import me.maybeizen.ZenTPA.config.ConfigManager;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.logging.Level;

public class CostManager {

    private final ConfigManager configManager;
    private Economy economy;

    public CostManager(ConfigManager configManager) {
        this.configManager = configManager;
        hookVault();
    }

    public void hookVault() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            economy = null;
            warnIfCurrencyCostSet();
            return;
        }

        try {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp != null) {
                economy = rsp.getProvider();
                Bukkit.getLogger().info("[ZenTPA] Vault economy hooked successfully.");
            } else {
                economy = null;
                Bukkit.getLogger().warning("[ZenTPA] Vault found but no economy provider is registered.");
                warnIfCurrencyCostSet();
            }
        } catch (Exception e) {
            economy = null;
            Bukkit.getLogger().log(Level.WARNING, "[ZenTPA] Failed to hook Vault economy", e);
            warnIfCurrencyCostSet();
        }
    }

    private void warnIfCurrencyCostSet() {
        if (configManager.getCurrencyCost() > 0) {
            Bukkit.getLogger().warning("╔════════════════════════════════════════════════╗");
            Bukkit.getLogger().warning("║  ZenTPA WARNING: currency-cost is set to       ║");
            Bukkit.getLogger().warning("║  " + String.format("%-46s", configManager.getCurrencyCost()) + "║");
            Bukkit.getLogger().warning("║  but no Vault economy provider was detected.   ║");
            Bukkit.getLogger().warning("║  Players will NOT be charged currency until     ║");
            Bukkit.getLogger().warning("║  a Vault-compatible economy plugin is loaded.  ║");
            Bukkit.getLogger().warning("╚════════════════════════════════════════════════╝");
        }
    }

    public CostResult canAfford(Player player) {
        if (player.hasPermission("zentpa.bypass.cost") && !configManager.isRequireCosts()) {
            return CostResult.SUCCESS;
        }

        int hungerCost = configManager.getHungerCost();
        if (hungerCost > 0 && player.getFoodLevel() < hungerCost) {
            return CostResult.INSUFFICIENT_HUNGER;
        }

        int xpCost = configManager.getXpCost();
        if (xpCost > 0 && player.getLevel() < xpCost) {
            return CostResult.INSUFFICIENT_XP;
        }

        double currencyCost = configManager.getCurrencyCost();
        if (currencyCost > 0) {
            if (economy == null) {
                Bukkit.getLogger().warning(
                        "[ZenTPA] currency-cost is configured but no economy provider is available. " +
                        "Player " + player.getName() + " was not charged.");
                return CostResult.SUCCESS;
            }
            if (!economy.has(player, currencyCost)) {
                return CostResult.INSUFFICIENT_CURRENCY;
            }
        }

        return CostResult.SUCCESS;
    }

    public void applyCosts(Player player) {
        if (player.hasPermission("zentpa.bypass.cost") && !configManager.isRequireCosts()) {
            return;
        }

        int hungerCost = configManager.getHungerCost();
        if (hungerCost > 0) {
            player.setFoodLevel(Math.max(0, player.getFoodLevel() - hungerCost));
        }

        int xpCost = configManager.getXpCost();
        if (xpCost > 0) {
            player.setLevel(Math.max(0, player.getLevel() - xpCost));
        }

        double currencyCost = configManager.getCurrencyCost();
        if (currencyCost > 0 && economy != null) {
            economy.withdrawPlayer(player, currencyCost);
        }
    }

    public boolean hasEconomy() {
        return economy != null;
    }

    public enum CostResult {
        SUCCESS,
        INSUFFICIENT_HUNGER,
        INSUFFICIENT_XP,
        INSUFFICIENT_CURRENCY
    }
}
