package me.maybeizen.zentpa.integration;

import java.util.UUID;
import java.util.function.BiFunction;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

final class ZenTPAExpansion extends PlaceholderExpansion {
  private final String version;
  private final BiFunction<UUID, String, String> values;

  ZenTPAExpansion(String version, BiFunction<UUID, String, String> values) {
    this.version = version;
    this.values = values;
  }

  @Override
  public @NotNull String getIdentifier() {
    return "zentpa";
  }

  @Override
  public @NotNull String getAuthor() {
    return "maybeizen";
  }

  @Override
  public @NotNull String getVersion() {
    return version;
  }

  @Override
  public int hashCode() {
    return java.util.Objects.hash(getIdentifier(), getAuthor(), getVersion());
  }

  @Override
  public boolean persist() {
    return true;
  }

  @Override
  public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
    return player == null ? "" : values.apply(player.getUniqueId(), params);
  }
}
