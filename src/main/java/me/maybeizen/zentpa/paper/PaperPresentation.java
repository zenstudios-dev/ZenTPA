package me.maybeizen.zentpa.paper;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import me.maybeizen.zentpa.application.port.Presentation;
import me.maybeizen.zentpa.application.port.TaskScheduler;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class PaperPresentation implements Presentation {
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final Configuration config;

  private final TaskScheduler scheduler;

  public PaperPresentation(Configuration config, TaskScheduler scheduler) {
    this.config = config;
    this.scheduler = scheduler;
  }

  private Component component(
      Configuration.Snapshot snapshot, String key, Map<String, String> values) {
    Component cached = snapshot.components().get(key);
    return cached != null
        ? cached
        : MessageUtil.parse(snapshot.messages().getOrDefault(key, key), values);
  }

  public void send(CommandSender sender, String key) {
    var snapshot = config.snapshot();
    Component message = snapshot.prefix().append(component(snapshot, key, Map.of()));
    if (sender instanceof Player player)
      dispatch(player.getUniqueId(), current -> current.sendMessage(message));
    else sender.sendMessage(message);
  }

  @Override
  public void message(UUID player, String key, Map<String, String> values) {
    var snapshot = config.snapshot();
    Component message = snapshot.prefix().append(component(snapshot, key, values));
    dispatch(player, current -> current.sendMessage(message));
  }

  @Override
  public void raw(UUID player, String key, Map<String, String> values) {
    Component message = component(config.snapshot(), key, values);
    dispatch(player, current -> current.sendMessage(message));
  }

  @Override
  public void sound(UUID player, String key) {
    var settings = config.settings();
    if (settings.enableSounds())
      dispatch(
          player,
          current -> VersionAdapter.playSound(current, settings.sounds().getOrDefault(key, "")));
  }

  @Override
  public void title(UUID player, TitleKind kind) {
    var snapshot = config.snapshot();
    var settings = snapshot.settings();
    if (!settings.enableTitles()) return;
    String suffix = kind.name().toLowerCase(Locale.ROOT);
    Title title =
        Title.title(
            component(snapshot, "title-" + suffix, Map.of()),
            component(snapshot, "subtitle-" + suffix, Map.of()),
            Title.Times.times(
                Ticks.duration(settings.titleFadeIn()),
                Ticks.duration(settings.titleStay()),
                Ticks.duration(settings.titleFadeOut())));
    dispatch(player, current -> current.showTitle(title));
  }

  private void dispatch(UUID player, java.util.function.Consumer<Player> action) {
    scheduler.player(
        player,
        () -> {
          Player current = Bukkit.getPlayer(player);
          if (current != null) action.accept(current);
        },
        () -> {});
  }
}
