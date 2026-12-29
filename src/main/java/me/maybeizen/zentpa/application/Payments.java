package me.maybeizen.zentpa.application;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import me.maybeizen.zentpa.application.port.EconomyBridge;
import me.maybeizen.zentpa.application.port.PlayerGateway;

/** All player and economy calls must occur on the player's owning scheduler. */
public final class Payments {
  public enum Result {
    SUCCESS,
    INSUFFICIENT_HUNGER,
    INSUFFICIENT_XP,
    INSUFFICIENT_CURRENCY,
    ECONOMY_UNAVAILABLE,
    PAYMENT_FAILED
  }

  public record Quote(int hunger, int xp, double currency, EconomyBridge economy) {}

  private final Supplier<Settings> settings;
  private final Supplier<EconomyBridge> economy;
  private final PlayerGateway players;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final Logger logger;

  public Payments(
      Supplier<Settings> settings,
      Supplier<EconomyBridge> economy,
      PlayerGateway players,
      Logger logger) {
    this.settings = settings;
    this.economy = economy;
    this.players = players;
    this.logger = logger;
  }

  public Quote quote(UUID player) {
    var current = settings.get();
    if (!current.requireCosts() && players.permission(player, "zentpa.bypass.cost"))
      return new Quote(0, 0, 0, null);
    return new Quote(current.hungerCost(), current.xpCost(), current.currencyCost(), economy.get());
  }

  public Result check(UUID player, Quote quote) {
    if (players.hunger(player) < quote.hunger()) return Result.INSUFFICIENT_HUNGER;
    if (players.levels(player) < quote.xp()) return Result.INSUFFICIENT_XP;
    if (quote.currency() > 0) {
      if (quote.economy() == null) return Result.ECONOMY_UNAVAILABLE;
      try {
        if (!quote.economy().has(player, quote.currency())) return Result.INSUFFICIENT_CURRENCY;
      } catch (RuntimeException e) {
        logger.log(Level.WARNING, "Economy balance check failed", e);
        return Result.ECONOMY_UNAVAILABLE;
      }
    }
    return Result.SUCCESS;
  }

  public Result charge(UUID player, Quote quote) {
    if (quote.currency() > 0) {
      try {
        if (quote.economy() == null || !quote.economy().withdraw(player, quote.currency()))
          return Result.PAYMENT_FAILED;
      } catch (RuntimeException e) {
        logger.log(Level.WARNING, "Economy withdrawal failed", e);
        return Result.PAYMENT_FAILED;
      }
    }
    if (quote.hunger() > 0)
      players.hunger(player, Math.max(0, players.hunger(player) - quote.hunger()));
    if (quote.xp() > 0) players.levels(player, Math.max(0, players.levels(player) - quote.xp()));
    return Result.SUCCESS;
  }
}
