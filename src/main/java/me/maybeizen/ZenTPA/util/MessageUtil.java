package me.maybeizen.ZenTPA.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;

import java.util.Map;
import java.util.regex.Pattern;

public final class MessageUtil {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private static final Pattern MINI_MESSAGE_PATTERN = Pattern.compile("<[a-zA-Z_/#][^>]*>");

    private MessageUtil() {}

    public static Component parse(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }

        if (MINI_MESSAGE_PATTERN.matcher(text).find()) {
            return MINI_MESSAGE.deserialize(text);
        }

        return LEGACY.deserialize(text);
    }

    public static Component parse(String text, Map<String, String> placeholders) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }

        String processed = text;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            processed = processed.replace("%" + entry.getKey() + "%", entry.getValue());
        }

        return parse(processed);
    }

    public static void send(CommandSender sender, Component prefix, Component message) {
        sender.sendMessage(prefix.append(message));
    }

    public static void send(CommandSender sender, Component message) {
        sender.sendMessage(message);
    }
}
