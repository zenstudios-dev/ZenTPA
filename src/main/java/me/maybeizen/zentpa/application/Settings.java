package me.maybeizen.zentpa.application;

import java.util.Map;

public record Settings(
    int requestTimeout,
    int cooldown,
    boolean defaultAccepting,
    boolean allowMultipleIncoming,
    int warmupSeconds,
    boolean cancelOnMove,
    int hungerCost,
    int xpCost,
    double currencyCost,
    boolean requireCosts,
    int blindnessDuration,
    int nauseaDuration,
    int invulnerabilitySeconds,
    int fireResistanceSeconds,
    boolean enableTitles,
    int titleFadeIn,
    int titleStay,
    int titleFadeOut,
    boolean enableSounds,
    Map<String, String> sounds,
    boolean debug) {
  public Settings {
    sounds = Map.copyOf(sounds);
  }
}
