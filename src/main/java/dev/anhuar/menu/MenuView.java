package dev.anhuar.menu;

import dev.anhuar.SizeChange;
import dev.anhuar.util.ColorUtil;
import dev.anhuar.util.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

// One screen, drawn from a section of menu.yml: title, rows, frame and items. All
// menus are built with this, so they share the frame, the back / close / page
// buttons and the click hints of the `common` section.
final class MenuView {

    private static volatile YamlConfiguration bundled;

    private final SizeChange plugin;
    private final String key;
    private final int rows;
    private final String frame;
    private final MenuHolder holder = new MenuHolder();
    private final Inventory inventory;

    MenuView(SizeChange plugin, String key, Map<String, String> placeholders) {
        this.plugin = plugin;
        this.key = key;
        ConfigurationSection config = section(plugin, key);
        this.frame = config.getString("frame", "full").toLowerCase(Locale.ROOT);
        this.rows = Math.clamp(config.getInt("rows", 6), frame.equals("full") ? 3 : 2, 6);
        this.inventory = Bukkit.createInventory(holder, rows * 9,
                ColorUtil.translate(MessageUtil.applyPlaceholders(config.getString("title", ""), placeholders)));
        holder.setInventory(inventory);
        clear();
    }

    // The section of the server's menu.yml, or the default one if it was deleted.
    static ConfigurationSection section(SizeChange plugin, String path) {
        ConfigurationSection section = plugin.getMenu().getConfig().getConfigurationSection(path);
        if (section == null) {
            section = bundled(plugin).getConfigurationSection(path);
        }
        return section != null ? section : new MemoryConfiguration();
    }

    private static YamlConfiguration bundled(SizeChange plugin) {
        if (bundled == null) {
            InputStream resource = plugin.getResource("menu.yml");
            bundled = resource == null ? new YamlConfiguration()
                    : YamlConfiguration.loadConfiguration(new InputStreamReader(resource, StandardCharsets.UTF_8));
        }
        return bundled;
    }

    // Back to just the frame, to draw the screen again without reopening it.
    void clear() {
        holder.clicks().clear();
        ItemStack border = item("common.border", Map.of());
        ItemStack corner = item("common.corner", Map.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, !isFrame(slot) ? null : isCorner(slot) ? corner : border);
        }
    }

    private boolean isFrame(int slot) {
        int row = slot / 9;
        int column = slot % 9;
        return switch (frame) {
            case "full" -> row == 0 || row == rows - 1 || column == 0 || column == 8;
            case "none" -> false;
            default -> row == rows - 1;
        };
    }

    private boolean isCorner(int slot) {
        int row = slot / 9;
        int column = slot % 9;
        return (row == 0 || row == rows - 1) && (column == 0 || column == 8);
    }

    // Where a list goes: everything but the frame and the bottom row.
    List<Integer> contentSlots() {
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < (rows - 1) * 9; slot++) {
            if (!isFrame(slot)) {
                slots.add(slot);
            }
        }
        return slots;
    }

    // Same number as contentSlots(), needed before the title can be written.
    static int pageSize(SizeChange plugin, String key) {
        ConfigurationSection config = section(plugin, key);
        boolean full = config.getString("frame", "full").equalsIgnoreCase("full");
        int rows = Math.clamp(config.getInt("rows", 6), full ? 3 : 2, 6);
        return full ? (rows - 2) * 7 : (rows - 1) * 9;
    }

    // ---- Items ----------------------------------------------------------

    private ItemStack item(String path, Map<String, String> placeholders) {
        return MenuItemFactory.build(plugin.getLogger(), section(plugin, path), List.of(), placeholders, false);
    }

    void set(int slot, ItemStack item, MenuHolder.Click click) {
        if (slot < 0 || slot >= inventory.getSize()) {
            return;
        }
        inventory.setItem(slot, item);
        if (click != null) {
            holder.clicks().put(slot, click);
        } else {
            holder.clicks().remove(slot);
        }
    }

    // An item of this menu at its own `slot`. `hint` names a list in common.hints.
    void button(String name, String hint, Map<String, String> placeholders, boolean glow, MenuHolder.Click click) {
        ConfigurationSection section = section(plugin, key + "." + name);
        set(section.getInt("slot", -1), entry(name, hint, placeholders, glow), click);
    }

    void button(String name, Map<String, String> placeholders, MenuHolder.Click click) {
        button(name, null, placeholders, false, click);
    }

    // {value} as the "on" or "off" text of the common section.
    Map<String, String> state(boolean on) {
        return MessageUtil.placeholder("value", section(plugin, "common.values").getString(on ? "on" : "off", ""));
    }

    // {value} as the chosen option, {options} as the whole list with it marked.
    Map<String, String> options(List<String> options, int chosen) {
        ConfigurationSection values = section(plugin, "common.values");
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < options.size(); i++) {
            lines.add(values.getString(i == chosen ? "option-selected" : "option", "{option}")
                    .replace("{option}", options.get(i)));
        }
        return new MessageUtil.PlaceholderBuilder()
                .add("value", chosen >= 0 ? options.get(chosen) : "-")
                .add("options", String.join("\n", lines)).build();
    }

    // The same item without placing it, for lists.
    ItemStack entry(String name, String hint, Map<String, String> placeholders, boolean glow) {
        List<String> hints = hint == null ? List.of() : section(plugin, "common.hints").getStringList(hint);
        return MenuItemFactory.build(plugin.getLogger(), section(plugin, key + "." + name), hints, placeholders, glow);
    }

    // An item of the `common` section, in the bottom row.
    private void common(String name, String hint, Map<String, String> placeholders, MenuHolder.Click click) {
        ConfigurationSection section = section(plugin, "common." + name);
        int column = section.getInt("column", -1);
        if (column >= 1 && column <= 9) {
            List<String> hints = hint == null ? List.of() : section(plugin, "common.hints").getStringList(hint);
            set((rows - 1) * 9 + column - 1,
                    MenuItemFactory.build(plugin.getLogger(), section, hints, placeholders, false), click);
        }
    }

    void back(Consumer<Player> action) {
        common("back", null, Map.of(), (player, click) -> action.accept(player));
    }

    void close() {
        common("close", null, Map.of(), (player, click) -> player.closeInventory());
    }

    // Left click asks in chat what to look for, right click shows everything.
    void search(String search, Consumer<Player> reopen, BiConsumer<Player, String> onSearch) {
        common("search", search.isEmpty() ? null : "search-active",
                new MessageUtil.PlaceholderBuilder().addSafe("search", search).build(), (player, click) -> {
            if (click.isRightClick()) {
                onSearch.accept(player, "");
                return;
            }
            plugin.getManagerHandler().getChatInputManager().request(player, "config-search-prompt",
                    input -> onSearch.accept(player, input.trim()), () -> reopen.accept(player));
        });
    }

    // `page` counts from 0; `open` is given the page to show.
    void pages(int page, int total, BiConsumer<Player, Integer> open) {
        Map<String, String> placeholders = pagePlaceholders(page, total);
        if (page > 0) {
            common("previous", null, placeholders, (player, click) -> open.accept(player, page - 1));
        }
        if (page < total - 1) {
            common("next", null, placeholders, (player, click) -> open.accept(player, page + 1));
        }
    }

    static Map<String, String> pagePlaceholders(int page, int total) {
        return new MessageUtil.PlaceholderBuilder().add("page", page + 1).add("total_pages", total).build();
    }

    // Every word must appear, in any order: "slime squish", "SLIME_SQUISH".
    static List<String> filter(Collection<String> values, String search) {
        String[] words = search.toLowerCase(Locale.ROOT).trim().split("\\s+");
        return values.stream().filter(value -> {
            String lower = value.toLowerCase(Locale.ROOT);
            return Arrays.stream(words).allMatch(lower::contains);
        }).toList();
    }

    static int totalPages(int items, int pageSize) {
        return Math.max(1, (items + pageSize - 1) / pageSize);
    }

    static <T> List<T> pageOf(List<T> items, int page, int pageSize) {
        int from = Math.min(items.size(), page * pageSize);
        return items.subList(from, Math.min(items.size(), from + pageSize));
    }

    void open(Player viewer) {
        viewer.openInventory(inventory);
    }
}
