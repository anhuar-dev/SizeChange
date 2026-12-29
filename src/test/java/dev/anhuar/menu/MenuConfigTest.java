package dev.anhuar.menu;

import dev.anhuar.util.ConfigUtil;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuConfigTest {

    private static final YamlConfiguration MENU = YamlConfiguration.loadConfiguration(new InputStreamReader(
            MenuConfigTest.class.getResourceAsStream("/menu.yml"), StandardCharsets.UTF_8));

    // What the menu classes ask for by name.
    private static final Map<String, List<String>> USED = Map.ofEntries(
            Map.entry("main", List.of("players", "regions", "worlds", "combat", "effects")),
            Map.entry("regions", List.of("entry", "entry-none", "entry-missing", "empty", "new", "worldguard")),
            Map.entry("worlds", List.of("entry", "entry-none", "entry-missing", "empty")),
            Map.entry("excluded-regions", List.of("entry", "entry-none", "entry-missing", "empty")),
            Map.entry("pick-sound", List.of("entry", "empty")),
            Map.entry("pick-particle", List.of("entry", "empty")),
            Map.entry("size-editor", List.of("current", "buttons", "type", "duration", "none", "delete")),
            Map.entry("confirm-delete", List.of("cancel", "confirm")),
            Map.entry("combat", List.of("items.size", "items.duration", "items.excluded-regions",
                    "items.actionbar", "items.bossbar", "items.chat")),
            Map.entry("effects", List.of("items.animation", "items.sound", "items.particle", "items.shape")),
            Map.entry("players", List.of("player", "player-temporary")),
            Map.entry("common", List.of("border", "corner", "back", "close", "previous", "next", "search")));

    @Test
    void everythingTheCodeUsesExists() {
        USED.forEach((menu, items) -> items.forEach(item ->
                assertTrue(MENU.isConfigurationSection(menu + "." + item), menu + "." + item)));
        for (String hint : List.of("open", "edit", "toggle", "module", "choice", "number", "rule", "player",
                "pick-preview", "search-active")) {
            assertFalse(MENU.getStringList("common.hints." + hint).isEmpty(), hint);
        }
        // Unquoted, YAML reads on / off as true / false.
        for (String value : List.of("on", "off", "forever", "option", "option-selected")) {
            assertNotNull(MENU.getString("common.values." + value), value);
        }
    }

    @Test
    void materialsExist() {
        for (String key : MENU.getKeys(true)) {
            if (key.endsWith(".material")) {
                assertNotNull(Material.getMaterial(MENU.getString(key)), key + ": " + MENU.getString(key));
            }
        }
    }

    @Test
    void noTwoItemsShareASlot() {
        for (String menu : USED.keySet()) {
            if (menu.equals("common")) {
                continue;
            }
            int size = MENU.getInt(menu + ".rows") * 9;
            Map<Integer, String> taken = new HashMap<>();
            // Only lists have pages, and those show the number in the title.
            boolean pages = MENU.getString(menu + ".title").contains("{page}");
            for (String button : pages ? List.of("back", "previous", "next", "search") : List.of("back")) {
                taken.put(size - 10 + MENU.getInt("common." + button + ".column"), button);
            }
            ConfigurationSection section = MENU.getConfigurationSection(menu);
            for (String key : section.getKeys(true)) {
                if (key.endsWith(".slot")) {
                    // One is for players, the other for regions and worlds.
                    if (menu.equals("size-editor") && key.equals("none.slot")) {
                        continue;
                    }
                    int slot = section.getInt(key);
                    assertTrue(slot >= 0 && slot < size, menu + "." + key);
                    assertNull(taken.put(slot, key), menu + "." + key + " shares slot " + slot);
                }
            }
        }
    }

    @Test
    void sizesAreReadAndLimited() {
        assertEquals(0.5, SizeMenu.parse("0,5"));
        assertEquals(2.0, SizeMenu.parse(" 2 "));
        assertNull(SizeMenu.parse("NaN"));
        assertNull(SizeMenu.parse("20"));
        assertNull(SizeMenu.parse("big"));
        assertEquals(0.3, SizeMenu.limit(0.1 + 0.2));
        assertEquals(0.0625, SizeMenu.limit(-5));
        assertEquals(16.0, SizeMenu.limit(99));
    }

    @Test
    void searchAndPages() {
        List<String> sounds = List.of("ENTITY_SLIME_SQUISH", "ENTITY_SLIME_JUMP", "UI_BUTTON_CLICK");
        assertEquals(sounds, MenuView.filter(sounds, ""));
        assertEquals(List.of("ENTITY_SLIME_SQUISH"), MenuView.filter(sounds, "squish slime"));
        assertEquals(1, MenuView.totalPages(0, 28));
        assertEquals(1, MenuView.totalPages(28, 28));
        assertEquals(2, MenuView.totalPages(29, 28));
        assertEquals(List.of("UI_BUTTON_CLICK"), MenuView.pageOf(sounds, 1, 2));
    }

    @Test
    void anOldMenuIsKeptAside(@TempDir Path folder) throws Exception {
        Logger logger = Logger.getAnonymousLogger();
        Path menu = folder.resolve("menu.yml");
        Files.writeString(menu, "list:\n  title: mine\n");
        ConfigUtil.replaceOutdated(folder.toFile(), "menu.yml", "menu-version", 2, logger);
        assertFalse(Files.exists(menu));
        assertTrue(Files.readString(folder.resolve("menu-old.yml")).contains("mine"));

        Files.writeString(menu, "menu-version: 2\n");
        ConfigUtil.replaceOutdated(folder.toFile(), "menu.yml", "menu-version", 2, logger);
        assertTrue(Files.exists(menu));
    }
}
