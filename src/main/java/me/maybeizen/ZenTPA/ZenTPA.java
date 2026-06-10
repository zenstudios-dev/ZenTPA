package me.maybeizen.ZenTPA;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import me.maybeizen.ZenTPA.command.*;
import me.maybeizen.ZenTPA.config.ConfigManager;
import me.maybeizen.ZenTPA.config.MessageManager;
import me.maybeizen.ZenTPA.database.DatabaseManager;
import me.maybeizen.ZenTPA.database.RequestRepository;
import me.maybeizen.ZenTPA.listener.PlayerMoveListener;
import me.maybeizen.ZenTPA.listener.PlayerQuitListener;
import me.maybeizen.ZenTPA.manager.*;
import me.maybeizen.ZenTPA.model.TpaRequest;
import me.maybeizen.ZenTPA.util.VersionAdapter;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

@SuppressWarnings("UnstableApiUsage")
public class ZenTPA extends JavaPlugin {

    private static ZenTPA instance;

    private ConfigManager configManager;
    private MessageManager messageManager;
    private DatabaseManager databaseManager;
    private RequestRepository requestRepository;
    private CooldownManager cooldownManager;
    private CostManager costManager;
    private ToggleManager toggleManager;
    private TeleportExecutor teleportExecutor;
    private RequestManager requestManager;

    @Override
    public void onEnable() {
        instance = this;

        VersionAdapter.init();

        configManager  = new ConfigManager(this);
        messageManager = new MessageManager(this);

        databaseManager   = new DatabaseManager(this);
        try {
            databaseManager.initialize();
        } catch (SQLException e) {
            getLogger().severe("[ZenTPA] Failed to initialise SQLite database — disabling plugin.");
            getLogger().severe(e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        requestRepository = new RequestRepository(databaseManager, getLogger());

        cooldownManager  = new CooldownManager(configManager);
        costManager      = new CostManager(configManager);
        toggleManager    = new ToggleManager(configManager, requestRepository);
        teleportExecutor = new TeleportExecutor(this, configManager, messageManager, costManager);
        requestManager   = new RequestManager(
                this, configManager, messageManager,
                cooldownManager, costManager, toggleManager,
                teleportExecutor, requestRepository
        );

        Map<java.util.UUID, Boolean> prefs = requestRepository.loadAllPreferences();
        toggleManager.loadFromDatabase(prefs);

        List<TpaRequest> requests = requestRepository.loadAllRequests();
        requestManager.loadFromDatabase(requests);
        if (!requests.isEmpty()) {
            getLogger().info("[ZenTPA] Restored " + requests.size() + " pending request(s) from database.");
        }

        getServer().getPluginManager().registerEvents(
                new PlayerMoveListener(configManager, teleportExecutor), this);
        getServer().getPluginManager().registerEvents(
                new PlayerQuitListener(requestManager), this);

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            var cmds = event.registrar();
            TpaCommand.register(cmds, this);
            TpaHereCommand.register(cmds, this);
            TpAcceptCommand.register(cmds, this);
            TpDenyCommand.register(cmds, this);
            TpToggleCommand.register(cmds, this);
            TpCancelCommand.register(cmds, this);
            TpListCommand.register(cmds, this);
            ZenTPAAdminCommand.register(cmds, this);
        });

        getLogger().info("ZenTPA " + getDescription().getVersion() + " has been enabled!");
    }

    @Override
    public void onDisable() {
        if (requestManager != null) {
            requestManager.cancelAll();
        }

        if (databaseManager != null) {
            databaseManager.close();
        }

        getLogger().info("ZenTPA has been disabled!");
        instance = null;
    }

    public void reloadPlugin() {
        configManager.reload();
        messageManager.reload();
        costManager.hookVault();
    }

    public static ZenTPA getInstance() { return instance; }

    public ConfigManager getConfigManager()         { return configManager; }
    public MessageManager getMessageManager()       { return messageManager; }
    public DatabaseManager getDatabaseManager()     { return databaseManager; }
    public RequestRepository getRequestRepository() { return requestRepository; }
    public CooldownManager getCooldownManager()     { return cooldownManager; }
    public CostManager getCostManager()             { return costManager; }
    public ToggleManager getToggleManager()         { return toggleManager; }
    public TeleportExecutor getTeleportExecutor()   { return teleportExecutor; }
    public RequestManager getRequestManager()       { return requestManager; }
}
