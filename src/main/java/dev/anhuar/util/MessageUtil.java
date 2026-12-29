package dev.anhuar.util;

import dev.anhuar.SizeChange;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MessageUtil {

    private static YamlConfiguration getMessageConfig() {
        return SizeChange.getInstance().getMessage().getConfig();
    }

    // A single-line message gets the `prefix` in front; a list is sent as written.
    // Safe from any thread: a player is messaged on the thread that owns them.
    public static void sendMessage(CommandSender sender, String path, Map<String, String> placeholders) {
        YamlConfiguration config = getMessageConfig();
        boolean isList = config.isList(path);
        List<String> lines = isList ? config.getStringList(path) : List.of(config.getString(path, ""));

        List<Component> components = new ArrayList<>(lines.size());
        for (String line : lines) {
            if (isList || !line.isEmpty()) {
                components.add(ColorUtil.translate(applyPlaceholders(line, placeholders)));
            }
        }

        if (!isList && !components.isEmpty()) {
            components.set(0, ColorUtil.translate(getMessage("prefix")).append(components.getFirst()));
        }

        if (sender instanceof Player player) {
            Tasks.run(SizeChange.getInstance(), player, () -> components.forEach(player::sendMessage));
        } else {
            components.forEach(sender::sendMessage);
        }
    }

    public static String applyPlaceholders(String text, Map<String, String> placeholders) {
        if (text == null) {
            return "";
        }
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            text = text.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return text;
    }

    public static void sendMessage(CommandSender sender, String path) {
        sendMessage(sender, path, Map.of());
    }

    public static String getMessage(String path) {
        return getMessageConfig().getString(path, "");
    }

    public static List<String> getLines(String path) {
        return getMessageConfig().getStringList(path);
    }

    public static Map<String, String> placeholder(String key, String value) {
        Map<String, String> map = new HashMap<>();
        map.put(key, value);
        return map;
    }

    public static class PlaceholderBuilder {
        private final Map<String, String> placeholders;

        public PlaceholderBuilder() {
            this(Map.of());
        }

        public PlaceholderBuilder(Map<String, String> initial) {
            placeholders = new HashMap<>(initial);
        }

        // For text somebody typed: tags in it are shown, not applied.
        public PlaceholderBuilder addSafe(String key, String value) {
            return add(key, MiniMessage.miniMessage().escapeTags(value));
        }

        public PlaceholderBuilder add(String key, String value) {
            placeholders.put(key, value);
            return this;
        }

        public PlaceholderBuilder add(String key, double value) {
            placeholders.put(key, String.valueOf(value));
            return this;
        }

        public PlaceholderBuilder add(String key, int value) {
            placeholders.put(key, String.valueOf(value));
            return this;
        }

        public Map<String, String> build() {
            return placeholders;
        }
    }
}
