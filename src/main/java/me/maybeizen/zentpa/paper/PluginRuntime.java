package me.maybeizen.zentpa.paper;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.time.Clock;
import me.maybeizen.zentpa.application.Payments;
import me.maybeizen.zentpa.application.PlaceholderValues;
import me.maybeizen.zentpa.application.Preferences;
import me.maybeizen.zentpa.application.RequestService;
import me.maybeizen.zentpa.application.TeleportWorkflow;
import me.maybeizen.zentpa.domain.CooldownLedger;
import me.maybeizen.zentpa.domain.RequestStore;
import me.maybeizen.zentpa.integration.Integrations;
import me.maybeizen.zentpa.persistence.SqlitePersistence;
import org.bukkit.plugin.java.JavaPlugin;

public final class PluginRuntime implements AutoCloseable {
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final JavaPlugin plugin;

  private SqlitePersistence persistence;
  private Preferences preferences;
  private RequestService requests;
  private Integrations integrations;

  public PluginRuntime(JavaPlugin plugin) {
    this.plugin = plugin;
  }

  public void start() {
    plugin.saveDefaultConfig();
    if (!plugin.getDataFolder().toPath().resolve("messages.yml").toFile().exists())
      plugin.saveResource("messages.yml", false);
    Configuration config = new Configuration(plugin.getDataFolder().toPath());
    Clock clock = Clock.systemUTC();
    PaperScheduler scheduler = new PaperScheduler(plugin);
    PaperPlayers players = new PaperPlayers();
    PaperPresentation presentation = new PaperPresentation(config, scheduler);
    VersionAdapter.init();
    persistence = new SqlitePersistence(plugin.getDataFolder().toPath(), plugin.getLogger(), clock);
    integrations = new Integrations(plugin);
    integrations.refreshEconomy();
    preferences = new Preferences(config::settings, persistence);
    CooldownLedger cooldowns = new CooldownLedger(clock);
    Payments payments =
        new Payments(config::settings, integrations::economy, players, plugin.getLogger());
    TeleportWorkflow teleports =
        new TeleportWorkflow(
            scheduler, players, presentation, payments, config::settings, plugin.getLogger());
    requests =
        new RequestService(
            config::settings,
            presentation,
            cooldowns,
            preferences,
            teleports,
            new RequestStore(persistence, clock),
            scheduler,
            players,
            clock);
    var stored = persistence.load();
    preferences.restore(stored.preferences());
    requests.start(stored.requests());
    plugin
        .getServer()
        .getPluginManager()
        .registerEvents(new PlayerListeners(config, teleports, requests), plugin);
    CommandRegistrar registrar =
        new CommandRegistrar(
            requests,
            presentation,
            scheduler,
            () -> {
              config.reload();
              integrations.refreshEconomy();
            },
            plugin.getLogger());
    plugin
        .getLifecycleManager()
        .registerEventHandler(
            LifecycleEvents.COMMANDS, event -> registrar.register(event.registrar()));
    integrations.registerPlaceholders(new PlaceholderValues(preferences, requests, cooldowns));
    plugin.getLogger().info("ZenTPA " + plugin.getPluginMeta().getVersion() + " has been enabled!");
  }

  @Override
  public void close() {
    if (preferences != null) preferences.close();
    if (requests != null) requests.cancelAll();
    if (integrations != null) integrations.close();
    if (persistence != null) persistence.close();
  }
}
