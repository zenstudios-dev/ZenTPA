package me.maybeizen.ZenTPA.config;

import me.maybeizen.ZenTPA.ZenTPA;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashMap;
import java.util.Map;

public class ConfigManager {

    private final ZenTPA plugin;

    private int requestTimeout;
    private int cooldown;
    private boolean defaultAccepting;
    private boolean allowMultipleIncoming;

    private int warmupSeconds;
    private boolean cancelOnMove;

    private int hungerCost;
    private int xpCost;
    private double currencyCost;
    private boolean requireCosts;

    private int blindnessDuration;
    private int nauseaDuration;
    private int invulnerabilitySeconds;
    private int fireResistanceSeconds;

    private boolean enableTitles;
    private int titleFadeIn;
    private int titleStay;
    private int titleFadeOut;

    private boolean enableSounds;
    private Map<String, String> sounds;

    private boolean debug;

    public ConfigManager(ZenTPA plugin) {
        this.plugin = plugin;
        plugin.saveDefaultConfig();
        loadValues();
    }

    public void reload() {
        plugin.reloadConfig();
        loadValues();
    }

    private void loadValues() {
        FileConfiguration config = plugin.getConfig();

        requestTimeout = config.getInt("request-timeout", 60);
        cooldown = config.getInt("cooldown", 10);
        defaultAccepting = config.getBoolean("default-accepting", true);
        allowMultipleIncoming = config.getBoolean("allow-multiple-incoming", true);

        warmupSeconds = config.getInt("warmup-seconds", 3);
        cancelOnMove = config.getBoolean("cancel-on-move", true);

        hungerCost = config.getInt("hunger-cost", 0);
        xpCost = config.getInt("xp-cost", 0);
        currencyCost = config.getDouble("currency-cost", 0);
        requireCosts = config.getBoolean("require-costs", false);

        blindnessDuration = config.getInt("blindness-duration", 0);
        nauseaDuration = config.getInt("nausea-duration", 0);
        invulnerabilitySeconds = config.getInt("invulnerability-seconds", 2);
        fireResistanceSeconds = config.getInt("fire-resistance-seconds", 0);

        enableTitles = config.getBoolean("enable-titles", true);
        titleFadeIn = config.getInt("title-fade-in", 10);
        titleStay = config.getInt("title-stay", 40);
        titleFadeOut = config.getInt("title-fade-out", 10);

        enableSounds = config.getBoolean("enable-sounds", true);
        sounds = loadSounds(config);

        debug = config.getBoolean("debug", false);
    }

    private Map<String, String> loadSounds(FileConfiguration config) {
        Map<String, String> result = new HashMap<>();
        ConfigurationSection section = config.getConfigurationSection("sounds");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                result.put(key, section.getString(key, ""));
            }
        }
        result.putIfAbsent("request-sent", "BLOCK_NOTE_BLOCK_HAT");
        result.putIfAbsent("request-received", "BLOCK_NOTE_BLOCK_PLING");
        result.putIfAbsent("accepted", "ENTITY_PLAYER_LEVELUP");
        result.putIfAbsent("denied", "BLOCK_NOTE_BLOCK_BASS");
        result.putIfAbsent("cancelled", "BLOCK_NOTE_BLOCK_BASS");
        result.putIfAbsent("teleport", "ENTITY_ENDERMAN_TELEPORT");
        return result;
    }

    public String getSound(String key) {
        return sounds.getOrDefault(key, "");
    }

    public int getRequestTimeout() { return requestTimeout; }
    public int getCooldown() { return cooldown; }
    public boolean isDefaultAccepting() { return defaultAccepting; }
    public boolean isAllowMultipleIncoming() { return allowMultipleIncoming; }
    public int getWarmupSeconds() { return warmupSeconds; }
    public boolean isCancelOnMove() { return cancelOnMove; }
    public int getHungerCost() { return hungerCost; }
    public int getXpCost() { return xpCost; }
    public double getCurrencyCost() { return currencyCost; }
    public boolean isRequireCosts() { return requireCosts; }
    public int getBlindnessDuration() { return blindnessDuration; }
    public int getNauseaDuration() { return nauseaDuration; }
    public int getInvulnerabilitySeconds() { return invulnerabilitySeconds; }
    public int getFireResistanceSeconds() { return fireResistanceSeconds; }
    public boolean isEnableTitles() { return enableTitles; }
    public int getTitleFadeIn() { return titleFadeIn; }
    public int getTitleStay() { return titleStay; }
    public int getTitleFadeOut() { return titleFadeOut; }
    public boolean isEnableSounds() { return enableSounds; }
    public Map<String, String> getSounds() { return sounds; }
    public boolean isDebug() { return debug; }
}
