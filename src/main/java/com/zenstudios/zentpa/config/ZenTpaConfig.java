package com.zenstudios.zentpa.config;

import com.zenstudios.zenlib.api.config.ConfigMigration;
import com.zenstudios.zenlib.api.config.ConfigNode;
import com.zenstudios.zenlib.api.config.ConfigSchema;
import com.zenstudios.zenlib.api.config.MutableConfigNode;
import com.zenstudios.zenlib.api.config.ValidationContext;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;

/** Immutable validated ZenTPA configuration model with automated v1 -> v2 schema migration. */
public record ZenTpaConfig(
    int requestTimeoutSeconds,
    int requestCooldownSeconds,
    int teleportCooldownSeconds,
    boolean defaultAccepting,
    boolean allowAutoAccept,
    boolean allowMultipleIncoming,
    int maxIncomingRequests,
    int maxOutgoingRequests,
    int warmupSeconds,
    boolean cancelOnMove,
    double movementTolerance,
    boolean cancelOnDamage,
    boolean cancelOnDeath,
    boolean actionBarCountdown,
    boolean allowCrossWorld,
    Set<String> disabledWorlds,
    boolean safeDestinationCheck,
    Set<Material> unsafeBlocks,
    int hungerCost,
    int xpCost,
    double currencyCost,
    EconomyPayer economyPayer,
    boolean requireCosts,
    boolean failClosedEconomy,
    boolean refundOnFailure,
    int blindnessSeconds,
    int nauseaSeconds,
    int invulnerabilitySeconds,
    int fireResistanceSeconds,
    boolean enableTitles,
    int titleFadeInTicks,
    int titleStayTicks,
    int titleFadeOutTicks,
    boolean enableSounds,
    Map<String, String> sounds,
    boolean enableGui,
    boolean debug) {

  public enum EconomyPayer {
    TELEPORTER,
    SENDER,
    TARGET
  }

  public static final int CURRENT_SCHEMA_VERSION = 2;

  public static ConfigSchema<ZenTpaConfig> schema() {
    return ConfigSchema.builder(CURRENT_SCHEMA_VERSION, ZenTpaConfig::map)
        .addMigration(v1ToV2Migration())
        .build();
  }

  private static ConfigMigration v1ToV2Migration() {
    return new ConfigMigration() {
      @Override
      public int fromVersion() {
        return 1;
      }

      @Override
      public int toVersion() {
        return 2;
      }

      @Override
      public void migrate(MutableConfigNode root) {
        // Preserve existing ZenTPA v1.x keys while introducing v2 capabilities.
        root.rename("cooldown", "request-cooldown");
        root.setIfAbsent("teleport-cooldown", 0);
        root.setIfAbsent("allow-auto-accept", false);
        root.setIfAbsent(
            "max-incoming-requests", root.getBoolean("allow-multiple-incoming", true) ? 10 : 1);
        root.setIfAbsent("max-outgoing-requests", 3);
        root.setIfAbsent("movement-tolerance", 0.35);
        root.setIfAbsent("cancel-on-damage", true);
        root.setIfAbsent("cancel-on-death", true);
        root.setIfAbsent("action-bar-countdown", true);
        root.setIfAbsent("allow-cross-world", true);
        root.setIfAbsent("disabled-worlds", List.of());
        root.setIfAbsent("safe-destination-check", true);
        root.setIfAbsent("economy-payer", "TELEPORTER");
        root.setIfAbsent("fail-closed-economy", true);
        root.setIfAbsent("refund-on-failure", true);
        root.setIfAbsent("enable-gui", true);
      }
    };
  }

  private static ZenTpaConfig map(ConfigNode root, ValidationContext v) {
    int timeout = v.requireRange("request-timeout", root.getInt("request-timeout", 60), 5, 3600);
    int reqCooldown =
        v.requireRange("request-cooldown", root.getInt("request-cooldown", 10), 0, 86400);
    int tpCooldown =
        v.requireRange("teleport-cooldown", root.getInt("teleport-cooldown", 0), 0, 86400);
    boolean defaultAccepting = root.getBoolean("default-accepting", true);
    boolean allowAutoAccept = root.getBoolean("allow-auto-accept", false);
    boolean allowMultiple = root.getBoolean("allow-multiple-incoming", true);
    int maxIncoming =
        v.requireRange(
            "max-incoming-requests",
            root.getInt("max-incoming-requests", allowMultiple ? 10 : 1),
            1,
            100);
    if (!allowMultiple) {
      maxIncoming = 1;
    }
    int maxOutgoing =
        v.requireRange("max-outgoing-requests", root.getInt("max-outgoing-requests", 3), 1, 50);

    int warmup = v.requireRange("warmup-seconds", root.getInt("warmup-seconds", 3), 0, 600);
    boolean cancelMove = root.getBoolean("cancel-on-move", true);
    double moveTolerance =
        v.requireNonNegative("movement-tolerance", root.getDouble("movement-tolerance", 0.35));
    boolean cancelDamage = root.getBoolean("cancel-on-damage", true);
    boolean cancelDeath = root.getBoolean("cancel-on-death", true);
    boolean actionBar = root.getBoolean("action-bar-countdown", true);

    boolean crossWorld = root.getBoolean("allow-cross-world", true);
    Set<String> disabledWorlds = Set.copyOf(root.getStringList("disabled-worlds"));
    boolean safeCheck = root.getBoolean("safe-destination-check", true);
    Set<Material> unsafe = parseMaterials(root.getStringList("unsafe-blocks"));

    int hunger = v.requireRange("hunger-cost", root.getInt("hunger-cost", 0), 0, 20);
    int xp = v.requireRange("xp-cost", root.getInt("xp-cost", 0), 0, 1000);
    double currency = v.requireNonNegative("currency-cost", root.getDouble("currency-cost", 0.0));
    EconomyPayer payer = parsePayer(root.getString("economy-payer", "TELEPORTER"), v);
    boolean requireCosts = root.getBoolean("require-costs", false);
    boolean failClosed = root.getBoolean("fail-closed-economy", true);
    boolean refundOnFailure = root.getBoolean("refund-on-failure", true);

    int blindness =
        v.requireRange("blindness-duration", root.getInt("blindness-duration", 0), 0, 600);
    int nausea = v.requireRange("nausea-duration", root.getInt("nausea-duration", 0), 0, 600);
    int invuln =
        v.requireRange(
            "invulnerability-seconds", root.getInt("invulnerability-seconds", 2), 0, 600);
    int fireRes =
        v.requireRange(
            "fire-resistance-seconds", root.getInt("fire-resistance-seconds", 0), 0, 600);

    boolean enableTitles = root.getBoolean("enable-titles", true);
    int fadeIn = v.requireRange("title-fade-in", root.getInt("title-fade-in", 10), 0, 200);
    int stay = v.requireRange("title-stay", root.getInt("title-stay", 40), 0, 1200);
    int fadeOut = v.requireRange("title-fade-out", root.getInt("title-fade-out", 10), 0, 200);

    boolean enableSounds = root.getBoolean("enable-sounds", true);
    Map<String, String> sounds = parseSounds(root);
    boolean enableGui = root.getBoolean("enable-gui", true);
    boolean debug = root.getBoolean("debug", false);

    return new ZenTpaConfig(
        timeout,
        reqCooldown,
        tpCooldown,
        defaultAccepting,
        allowAutoAccept,
        allowMultiple,
        maxIncoming,
        maxOutgoing,
        warmup,
        cancelMove,
        moveTolerance,
        cancelDamage,
        cancelDeath,
        actionBar,
        crossWorld,
        disabledWorlds,
        safeCheck,
        unsafe,
        hunger,
        xp,
        currency,
        payer,
        requireCosts,
        failClosed,
        refundOnFailure,
        blindness,
        nausea,
        invuln,
        fireRes,
        enableTitles,
        fadeIn,
        stay,
        fadeOut,
        enableSounds,
        sounds,
        enableGui,
        debug);
  }

  private static EconomyPayer parsePayer(String raw, ValidationContext v) {
    try {
      return EconomyPayer.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ignored) {
      v.error("economy-payer", "must be one of TELEPORTER, SENDER, TARGET (got " + raw + ")");
      return EconomyPayer.TELEPORTER;
    }
  }

  private static Set<Material> parseMaterials(List<String> entries) {
    if (entries.isEmpty()) {
      return defaultUnsafeMaterials();
    }
    Set<Material> parsed = new HashSet<>();
    for (String entry : entries) {
      Material m = Material.matchMaterial(entry.trim());
      if (m != null) {
        parsed.add(m);
      }
    }
    return parsed.isEmpty() ? defaultUnsafeMaterials() : Set.copyOf(parsed);
  }

  public static Set<Material> defaultUnsafeMaterials() {
    return Set.of(
        Material.LAVA,
        Material.FIRE,
        Material.SOUL_FIRE,
        Material.CACTUS,
        Material.MAGMA_BLOCK,
        Material.SWEET_BERRY_BUSH,
        Material.WITHER_ROSE,
        Material.POWDER_SNOW,
        Material.CAMPFIRE,
        Material.SOUL_CAMPFIRE,
        Material.POINTED_DRIPSTONE);
  }

  private static Map<String, String> parseSounds(ConfigNode root) {
    Map<String, String> map = new HashMap<>();
    root.findSection("sounds")
        .ifPresent(sec -> {
          for (String key : sec.keys()) {
            map.put(key, sec.getString(key, ""));
          }
        });
    map.putIfAbsent("request-sent", "BLOCK_NOTE_BLOCK_HAT");
    map.putIfAbsent("request-received", "BLOCK_NOTE_BLOCK_PLING");
    map.putIfAbsent("accepted", "ENTITY_PLAYER_LEVELUP");
    map.putIfAbsent("denied", "BLOCK_NOTE_BLOCK_BASS");
    map.putIfAbsent("cancelled", "BLOCK_NOTE_BLOCK_BASS");
    map.putIfAbsent("teleport", "ENTITY_ENDERMAN_TELEPORT");
    return Map.copyOf(map);
  }
}
