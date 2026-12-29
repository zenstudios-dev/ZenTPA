package me.maybeizen.zentpa.paper;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import me.maybeizen.zentpa.application.Settings;
import me.maybeizen.zentpa.application.port.PlayerGateway;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class PaperPlayers implements PlayerGateway {
  private Player player(UUID id) {
    return Objects.requireNonNull(Bukkit.getPlayer(id), "Player disconnected: " + id);
  }

  public static PlayerRef reference(Player player) {
    return new PlayerRef(player.getUniqueId(), player.getName());
  }

  @Override
  public PlayerRef find(UUID id) {
    Player player = Bukkit.getPlayer(id);
    return player == null ? null : reference(player);
  }

  @Override
  public Destination location(UUID id) {
    Location location = player(id).getLocation();
    return new Destination(
        Objects.requireNonNull(location.getWorld()).getUID(),
        location.getX(),
        location.getY(),
        location.getZ(),
        location.getYaw(),
        location.getPitch());
  }

  @Override
  public CompletionStage<Boolean> teleport(UUID id, Destination destination) {
    var world = Bukkit.getWorld(destination.world());
    if (world == null) return CompletableFuture.completedFuture(false);
    return player(id)
        .teleportAsync(
            new Location(
                world,
                destination.x(),
                destination.y(),
                destination.z(),
                destination.yaw(),
                destination.pitch()));
  }

  @Override
  public boolean permission(UUID id, String permission) {
    return player(id).hasPermission(permission);
  }

  @Override
  public int hunger(UUID id) {
    return player(id).getFoodLevel();
  }

  @Override
  public int levels(UUID id) {
    return player(id).getLevel();
  }

  @Override
  public void hunger(UUID id, int value) {
    player(id).setFoodLevel(value);
  }

  @Override
  public void levels(UUID id, int value) {
    player(id).setLevel(value);
  }

  @Override
  public void arrivalEffects(UUID id, Settings settings) {
    effect(id, PotionEffectType.BLINDNESS, settings.blindnessDuration(), 0);
    effect(id, PotionEffectType.NAUSEA, settings.nauseaDuration(), 0);
    effect(id, PotionEffectType.RESISTANCE, settings.invulnerabilitySeconds(), 255);
    effect(id, PotionEffectType.FIRE_RESISTANCE, settings.fireResistanceSeconds(), 0);
  }

  private void effect(UUID id, PotionEffectType type, int seconds, int strength) {
    if (seconds > 0)
      player(id)
          .addPotionEffect(
              new PotionEffect(
                  type,
                  (int) Math.min(Integer.MAX_VALUE, seconds * 20L),
                  strength,
                  false,
                  false,
                  false));
  }
}
