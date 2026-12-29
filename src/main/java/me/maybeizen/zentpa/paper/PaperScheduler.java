package me.maybeizen.zentpa.paper;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import me.maybeizen.zentpa.application.port.TaskHandle;
import me.maybeizen.zentpa.application.port.TaskScheduler;
import org.bukkit.entity.Player;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;

public final class PaperScheduler implements TaskScheduler {
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final Plugin plugin;

  public PaperScheduler(Plugin plugin) {
    this.plugin = plugin;
  }

  @Override
  public void player(UUID id, Runnable action, Runnable retired) {
    AtomicBoolean ended = new AtomicBoolean();
    Runnable retireOnce =
        () -> {
          if (ended.compareAndSet(false, true)) retired.run();
        };
    Player player = plugin.getServer().getPlayer(id);
    if (!plugin.isEnabled() || player == null) {
      retireOnce.run();
      return;
    }
    Runnable guarded =
        () -> {
          if (!ended.compareAndSet(false, true)) return;
          if (plugin.isEnabled() && player.isOnline()) action.run();
          else retired.run();
        };
    try {
      if (plugin.getServer().isOwnedByCurrentRegion(player)) guarded.run();
      else if (!player.getScheduler().execute(plugin, guarded, retireOnce, 1)) retireOnce.run();
    } catch (IllegalPluginAccessException e) {
      if (plugin.isEnabled()) throw e;
      retireOnce.run();
    }
  }

  @Override
  public TaskHandle repeatPlayer(
      UUID id, Consumer<TaskHandle> action, Runnable retired, long ticks) {
    Player player = plugin.getServer().getPlayer(id);
    if (!plugin.isEnabled() || player == null) {
      retired.run();
      return null;
    }
    var task =
        player
            .getScheduler()
            .runAtFixedRate(
                plugin, current -> action.accept(current::cancel), retired, ticks, ticks);
    return task == null ? null : task::cancel;
  }

  @Override
  public TaskHandle repeatAsync(Runnable action, long seconds) {
    var task =
        plugin
            .getServer()
            .getAsyncScheduler()
            .runAtFixedRate(plugin, ignored -> action.run(), seconds, seconds, TimeUnit.SECONDS);
    return task::cancel;
  }

  @Override
  public void global(Runnable action) {
    plugin.getServer().getGlobalRegionScheduler().execute(plugin, action);
  }
}
