package me.maybeizen.ZenTPA.util;

import me.maybeizen.ZenTPA.config.ConfigManager;

import java.util.logging.Logger;

public class DebugLogger {

    private final Logger logger;
    private final ConfigManager configManager;

    public DebugLogger(Logger logger, ConfigManager configManager) {
        this.logger = logger;
        this.configManager = configManager;
    }

    public void log(String message) {
        if (configManager.isDebug()) {
            logger.info("[DEBUG] " + message);
        }
    }

    public void warn(String message) {
        if (configManager.isDebug()) {
            logger.warning("[DEBUG] " + message);
        }
    }
}
