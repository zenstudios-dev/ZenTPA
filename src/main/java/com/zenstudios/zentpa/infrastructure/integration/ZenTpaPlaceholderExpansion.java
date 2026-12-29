package com.zenstudios.zentpa.infrastructure.integration;

import com.zenstudios.zentpa.application.PreferenceService;
import com.zenstudios.zentpa.application.TpaService;
import java.util.Objects;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** Optional PlaceholderAPI expansion isolated from core ZenTPA business logic. */
public final class ZenTpaPlaceholderExpansion extends PlaceholderExpansion {

  private final String version;
  private final TpaService tpaService;
  private final PreferenceService preferences;

  public ZenTpaPlaceholderExpansion(
      String version, TpaService tpaService, PreferenceService preferences) {
    this.version = Objects.requireNonNull(version, "version");
    this.tpaService = Objects.requireNonNull(tpaService, "tpaService");
    this.preferences = Objects.requireNonNull(preferences, "preferences");
  }

  @Override
  public String getIdentifier() {
    return "zentpa";
  }

  @Override
  public String getAuthor() {
    return "Zen Studios";
  }

  @Override
  public String getVersion() {
    return version;
  }

  @Override
  public boolean persist() {
    return true;
  }

  @Override
  public String onRequest(OfflinePlayer player, String params) {
    if (player == null || params == null) {
      return "";
    }
    return switch (params) {
      case "requests_pending", "incoming_count" ->
          String.valueOf(tpaService.incomingCount(player.getUniqueId()));
      case "outgoing_count" -> String.valueOf(tpaService.outgoingCount(player.getUniqueId()));
      case "cooldown_remaining", "cooldown" ->
          String.valueOf(tpaService.cooldownRemainingSeconds(player.getUniqueId()));
      case "requests_enabled", "accepting" ->
          String.valueOf(preferences.get(player.getUniqueId()).acceptingRequests());
      default -> null;
    };
  }
}
