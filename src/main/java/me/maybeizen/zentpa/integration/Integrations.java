package me.maybeizen.zentpa.integration;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.logging.Level;
import me.maybeizen.zentpa.application.port.EconomyBridge;
import org.bukkit.plugin.Plugin;

public final class Integrations implements AutoCloseable {
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final Plugin plugin;

  private volatile EconomyBridge economy;
  private Runnable unregister = () -> {};

  public Integrations(Plugin plugin) {
    this.plugin = plugin;
  }

  public EconomyBridge economy() {
    return economy;
  }

  public void refreshEconomy() {
    EconomyBridge discovered = null;
    if (plugin.getServer().getPluginManager().isPluginEnabled("Vault")) {
      try {
        discovered = VaultBridge.discover();
      } catch (LinkageError | RuntimeException e) {
        plugin.getLogger().log(Level.WARNING, "Could not hook Vault", e);
      }
    }
    economy = discovered;
  }

  public void registerPlaceholders(BiFunction<UUID, String, String> values) {
    if (!plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) return;
    try {
      ZenTPAExpansion expansion = new ZenTPAExpansion(plugin.getPluginMeta().getVersion(), values);
      if (expansion.register()) unregister = expansion::unregister;
      else plugin.getLogger().warning("Could not register ZenTPA placeholders");
    } catch (LinkageError | RuntimeException e) {
      plugin.getLogger().log(Level.WARNING, "Could not hook PlaceholderAPI", e);
    }
  }

  @Override
  public void close() {
    unregister.run();
    unregister = () -> {};
    economy = null;
  }
}
