package me.maybeizen.zentpa;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import me.clip.placeholderapi.PlaceholderAPI;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/** Disposable test-only economy. Never included in the release plugin JAR. */
public final class VerificationPlugin extends JavaPlugin implements org.bukkit.event.Listener {
  private final Map<UUID, Double> balances = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> withdrawals = new ConcurrentHashMap<>();

  @Override
  public void onEnable() {
    getLifecycleManager()
        .registerEventHandler(
            io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents.COMMANDS,
            event -> {
              var node =
                  io.papermc.paper.command.brigadier.Commands.literal("zentpaverify")
                      .then(
                          io.papermc.paper.command.brigadier.Commands.argument(
                                  "action",
                                  com.mojang.brigadier.arguments.StringArgumentType.word())
                              .executes(
                                  context -> {
                                    if (context.getSource().getSender() instanceof Player player)
                                      verify(
                                          player,
                                          com.mojang.brigadier.arguments.StringArgumentType
                                              .getString(context, "action"));
                                    return 1;
                                  }));
              event.registrar().register(node.build(), "Test fixture", java.util.List.of());
            });
    getServer().getPluginManager().registerEvents(this, this);
    Economy provider =
        (Economy)
            Proxy.newProxyInstance(
                Economy.class.getClassLoader(),
                new Class<?>[] {Economy.class},
                (proxy, method, args) -> {
                  UUID id =
                      args != null && args.length > 0 && args[0] instanceof OfflinePlayer player
                          ? player.getUniqueId()
                          : null;
                  double balance = id == null ? 100 : balances.getOrDefault(id, 100.0);
                  return switch (method.getName()) {
                    case "getName" -> "ZenTPAVerifier";
                    case "isEnabled", "hasAccount", "createPlayerAccount" -> true;
                    case "hasBankSupport" -> false;
                    case "fractionalDigits" -> 2;
                    case "currencyNameSingular", "currencyNamePlural" -> "credits";
                    case "getBalance" -> balance;
                    case "has" -> balance >= ((Number) args[args.length - 1]).doubleValue();
                    case "withdrawPlayer" -> {
                      double amount = ((Number) args[args.length - 1]).doubleValue();
                      if (id == null || balance < amount)
                        yield new EconomyResponse(
                            0, balance, EconomyResponse.ResponseType.FAILURE, "Insufficient funds");
                      balances.put(id, balance - amount);
                      withdrawals.merge(id, 1, Integer::sum);
                      yield new EconomyResponse(
                          amount, balance - amount, EconomyResponse.ResponseType.SUCCESS, null);
                    }
                    case "getBanks" -> List.of();
                    case "format" -> String.valueOf(args[0]);
                    case "toString" -> "ZenTPAVerifier economy";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default ->
                        throw new UnsupportedOperationException(
                            "Unused test economy operation: " + method.getName());
                  };
                });
    getServer()
        .getServicesManager()
        .register(Economy.class, provider, this, ServicePriority.Highest);
  }

  @org.bukkit.event.EventHandler
  public void onMove(org.bukkit.event.player.PlayerMoveEvent event) {
    if (event.getPlayer().getName().equals("ZenTpaAlice")
        && event.getFrom().getBlockX() != event.getTo().getBlockX()) {
      getLogger()
          .info("VERIFY movement: " + event.getFrom().getX() + " -> " + event.getTo().getX());
    }
  }

  private void verify(Player player, String action) {
    if (action.equals("position")) {
      player.sendMessage("VERIFY position: " + player.getLocation());
    } else if (action.equals("placeholders")) {
      player.sendMessage(
          "VERIFY placeholders: "
              + PlaceholderAPI.setPlaceholders(
                  player,
                  "%zentpa_accepting%|%zentpa_incoming_count%|%zentpa_outgoing_count%|%zentpa_cooldown%"));
    } else if (action.equals("balance")) {
      player.sendMessage(
          "VERIFY balance: "
              + balances.getOrDefault(player.getUniqueId(), 100.0)
              + " withdrawals: "
              + withdrawals.getOrDefault(player.getUniqueId(), 0));
    }
  }
}
