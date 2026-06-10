package me.maybeizen.ZenTPA.config;

import me.maybeizen.ZenTPA.ZenTPA;
import me.maybeizen.ZenTPA.util.MessageUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

public class MessageManager {

    private final ZenTPA plugin;
    private final File messagesFile;
    private final HashMap<String, String> messages = new HashMap<>();
    private Component prefix = Component.empty();

    public MessageManager(ZenTPA plugin) {
        this.plugin = plugin;
        this.messagesFile = new File(plugin.getDataFolder(), "messages.yml");

        if (!messagesFile.exists()) {
            plugin.saveResource("messages.yml", false);
        }

        load();
    }

    public void reload() {
        messages.clear();
        load();
    }

    private void load() {
        FileConfiguration config = YamlConfiguration.loadConfiguration(messagesFile);

        for (String key : config.getKeys(false)) {
            Object value = config.get(key);
            if (value instanceof String str) {
                messages.put(key, str);
            }
        }

        String rawPrefix = messages.getOrDefault("prefix", "&d&lZENTPA &8» &r");
        prefix = MessageUtil.parse(rawPrefix);
    }

    public String getRaw(String key) {
        return messages.getOrDefault(key, key);
    }

    public Component getComponent(String key) {
        return MessageUtil.parse(getRaw(key));
    }

    public Component getComponent(String key, Map<String, String> placeholders) {
        return MessageUtil.parse(getRaw(key), placeholders);
    }

    public Component getPrefix() {
        return prefix;
    }

    public void send(CommandSender sender, String key) {
        MessageUtil.send(sender, prefix, getComponent(key));
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        MessageUtil.send(sender, prefix, getComponent(key, placeholders));
    }

    public void sendRaw(CommandSender sender, String key) {
        MessageUtil.send(sender, getComponent(key));
    }

    public void sendRaw(CommandSender sender, String key, Map<String, String> placeholders) {
        MessageUtil.send(sender, getComponent(key, placeholders));
    }
}
