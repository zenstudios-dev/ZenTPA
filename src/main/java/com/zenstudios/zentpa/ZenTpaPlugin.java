package com.zenstudios.zentpa;

import com.zenstudios.zenlib.api.ZenLibApi;
import com.zenstudios.zenlib.api.ZenLibProvider;
import com.zenstudios.zenlib.api.ZenVersion;
import com.zenstudios.zenlib.api.config.ManagedConfig;
import com.zenstudios.zenlib.api.lifecycle.PluginLifecycle;
import com.zenstudios.zenlib.api.message.MessageBundle;
import com.zenstudios.zentpa.api.ZenTpaApi;
import com.zenstudios.zentpa.application.PreferenceService;
import com.zenstudios.zentpa.application.TpaService;
import com.zenstudios.zentpa.config.ZenTpaConfig;
import com.zenstudios.zentpa.infrastructure.integration.ZenTpaPlaceholderExpansion;
import com.zenstudios.zentpa.infrastructure.persistence.SqlitePreferenceStore;
import com.zenstudios.zentpa.paper.RequestGui;
import com.zenstudios.zentpa.paper.ZenTpaCommands;
import com.zenstudios.zentpa.paper.ZenTpaListeners;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.time.Clock;
import java.util.Locale;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/** Composition root and lifecycle coordinator for ZenTPA. */
public final class ZenTpaPlugin extends JavaPlugin {

  public static final ZenVersion MINIMUM_ZENLIB_VERSION = ZenVersion.parse("0.1.0");

  private PluginLifecycle lifecycle;

  @Override
  public void onEnable() {
    ZenLibApi zenLib = getServer().getServicesManager().load(ZenLibApi.class);
    if (zenLib == null) {
      zenLib = ZenLibProvider.find().orElse(null);
    }
    if (zenLib == null || !zenLib.isApiCompatible(MINIMUM_ZENLIB_VERSION)) {
      getLogger()
          .severe(
              "ZenTPA requires ZenLib compatible with "
                  + MINIMUM_ZENLIB_VERSION
                  + ". Disabling plugin.");
      getServer().getPluginManager().disablePlugin(this);
      return;
    }

    final ZenLibApi api = zenLib;
    lifecycle = api.lifecycle(this);
    lifecycle.initialize(() -> {
      ManagedConfig<ZenTpaConfig> config =
          api.configs().load(this, "config.yml", ZenTpaConfig.schema());
      MessageBundle messages = api.messages().load(this, Locale.US, "en_US");

      SqlitePreferenceStore store =
          lifecycle.track(new SqlitePreferenceStore(getDataFolder().toPath(), getLogger()));
      PreferenceService preferences = new PreferenceService(config::current, store);
      preferences.loadAll();

      TpaService service =
          lifecycle.track(
              new TpaService(this, api, config::current, messages, preferences, Clock.systemUTC()));
      service.start();

      lifecycle.registerService(ZenTpaApi.class, service);
      getServer()
          .getServicesManager()
          .register(ZenTpaApi.class, service, this, ServicePriority.Normal);
      lifecycle.onClose(() -> getServer().getServicesManager().unregisterAll(this));

      RequestGui gui = new RequestGui(service);
      getServer().getPluginManager().registerEvents(new ZenTpaListeners(service, gui), this);

      ZenTpaCommands commands =
          new ZenTpaCommands(
              this,
              api,
              service,
              preferences,
              messages,
              config::current,
              gui,
              () -> {
                var cfgRes = config.reload();
                var msgRes = messages.reload();
                api.economy().refresh();
                if (!cfgRes.success() || !msgRes.success()) {
                  throw new IllegalStateException("Reload validation failed");
                }
              });
      getLifecycleManager()
          .registerEventHandler(
              LifecycleEvents.COMMANDS, event -> commands.register(event.registrar()));

      registerOptionalPlaceholders(service, preferences);
      getLogger()
          .info(
              "ZenTPA "
                  + getPluginMeta().getVersion()
                  + " enabled (ZenLib "
                  + api.apiVersion()
                  + ").");
    });
  }

  private void registerOptionalPlaceholders(TpaService service, PreferenceService preferences) {
    if (getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) {
      return;
    }
    try {
      ZenTpaPlaceholderExpansion expansion =
          new ZenTpaPlaceholderExpansion(getPluginMeta().getVersion(), service, preferences);
      if (expansion.register()) {
        lifecycle.onClose(expansion::unregister);
        getLogger().info("Registered ZenTPA PlaceholderAPI expansion.");
      }
    } catch (LinkageError | RuntimeException error) {
      getLogger().warning("Could not register PlaceholderAPI expansion: " + error.getMessage());
    }
  }

  @Override
  public void onDisable() {
    if (lifecycle != null) {
      lifecycle.close();
      lifecycle = null;
    }
    getLogger().info("ZenTPA disabled.");
  }
}
