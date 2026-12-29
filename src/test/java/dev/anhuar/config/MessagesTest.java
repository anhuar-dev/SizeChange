package dev.anhuar.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The default texts: every tag must be understood, every click must be a real
// command, and only the white / gray / yellow palette may be used.
class MessagesTest {

    private static final Pattern STYLE_TAG = Pattern.compile("</?(click|hover|bold|reset|yellow|white|gray|dark_gray)\\b");
    private static final Pattern OTHER_COLOUR = Pattern.compile(
            "<(red|green|blue|aqua|gold|black|light_purple|dark_(?!gray)\\w+|#[0-9A-Fa-f]{6})>");

    private static YamlConfiguration load(String name) {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                MessagesTest.class.getResourceAsStream("/" + name), StandardCharsets.UTF_8));
    }

    private static List<String> texts(YamlConfiguration yaml, String key) {
        return yaml.isList(key) ? yaml.getStringList(key) : List.of(String.valueOf(yaml.get(key)));
    }

    @Test
    void messagesAreWellFormed() {
        YamlConfiguration yaml = load("message.yml");
        assertFalse(yaml.getKeys(false).isEmpty());
        for (String key : yaml.getKeys(false)) {
            for (String text : texts(yaml, key)) {
                Component parsed = MiniMessage.miniMessage().deserialize(text);
                String shown = PlainTextComponentSerializer.plainText().serialize(parsed);
                assertFalse(STYLE_TAG.matcher(shown).find(), key + " shows a raw tag: " + shown);
                checkClicks(key, parsed);
            }
        }
    }

    @Test
    void onlyThePaletteIsUsed() {
        for (String file : List.of("message.yml", "menu.yml")) {
            YamlConfiguration yaml = load(file);
            for (String key : yaml.getKeys(true)) {
                if (!yaml.isConfigurationSection(key)) {
                    texts(yaml, key).forEach(text ->
                            assertFalse(OTHER_COLOUR.matcher(text).find(), file + " " + key + ": " + text));
                }
            }
        }
    }

    @Test
    void argumentsInHelpStayVisible() {
        MiniMessage mini = MiniMessage.miniMessage();
        String help = PlainTextComponentSerializer.plainText().serialize(
                mini.deserialize(String.join("\n", load("message.yml").getStringList("help-region"))));
        assertTrue(help.contains("<names...|*>"), help);
        assertTrue(help.contains("<size|deny|none>"), help);
        assertTrue(help.contains("<on|off>"), help);
        assertEquals(-1, help.indexOf("</"));
    }

    private static void checkClicks(String key, Component component) {
        ClickEvent click = component.clickEvent();
        if (click != null) {
            assertTrue(click.value().startsWith("/sizechange "), key + ": " + click.value());
        }
        component.children().forEach(child -> checkClicks(key, child));
    }
}
