package me.maybeizen.zentpa;

import me.maybeizen.zentpa.paper.PluginRuntime;
import org.bukkit.plugin.java.JavaPlugin;

public final class ZenTPA extends JavaPlugin {
  private PluginRuntime runtime;

  @Override
  public void onEnable() {
    runtime = new PluginRuntime(this);
    runtime.start();
  }

  @Override
  public void onDisable() {
    if (runtime != null) runtime.close();
    getLogger().info("ZenTPA has been disabled!");
  }
}
