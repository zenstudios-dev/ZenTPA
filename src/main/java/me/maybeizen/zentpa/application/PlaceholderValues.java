package me.maybeizen.zentpa.application;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiFunction;
import me.maybeizen.zentpa.domain.CooldownLedger;

public final class PlaceholderValues implements BiFunction<UUID, String, String> {
  private final Preferences preferences;
  private final RequestService requests;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final CooldownLedger cooldowns;

  public PlaceholderValues(
      Preferences preferences, RequestService requests, CooldownLedger cooldowns) {
    this.preferences = preferences;
    this.requests = requests;
    this.cooldowns = cooldowns;
  }

  @Override
  public String apply(UUID player, String parameter) {
    return switch (parameter.toLowerCase(Locale.ROOT)) {
      case "accepting" -> Boolean.toString(preferences.accepting(player));
      case "incoming_count" -> Integer.toString(requests.getIncomingCount(player));
      case "outgoing_count" -> requests.hasOutgoing(player) ? "1" : "0";
      case "cooldown" -> Integer.toString(cooldowns.remaining(player));
      default -> null;
    };
  }
}
