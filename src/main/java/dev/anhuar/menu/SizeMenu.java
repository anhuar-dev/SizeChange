package dev.anhuar.menu;

import dev.anhuar.SizeChange;
import dev.anhuar.manager.SizeManager;
import dev.anhuar.util.DurationUtil;
import dev.anhuar.util.MessageUtil;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

// Choose a size: one click applies it, there is nothing to save. A preset (`set` in
// menu.yml) also goes back; a step (`add`) stays, to keep adjusting.
class SizeMenu {

    private static final String KEY = "size-editor";
    private static final long FOREVER = 0;

    @FunctionalInterface
    interface Change {
        // `duration` is in milliseconds, 0 for ever.
        void apply(Player player, double size, long duration);
    }

    private final SizeChange plugin;
    private final String name;
    private final Change onChange;
    private final Consumer<Player> back;
    private Double size;    // null while there is none

    private Consumer<Player> onRemove;
    private Consumer<Player> onDelete;
    private final List<Long> durations = new ArrayList<>(List.of(FOREVER));
    private int duration;

    SizeMenu(SizeChange plugin, String name, Double current, Change onChange, Consumer<Player> back) {
        this.plugin = plugin;
        this.name = name;
        this.size = current;
        this.onChange = onChange;
        this.back = back;
    }

    // Adds a button to have no size at all.
    SizeMenu removable(Consumer<Player> onRemove) {
        this.onRemove = onRemove;
        return this;
    }

    // Adds a button to delete the region itself.
    SizeMenu deletable(Consumer<Player> onDelete) {
        this.onDelete = onDelete;
        return this;
    }

    // Lets the size be for a while. The times come from menu.yml.
    SizeMenu timed(boolean forever) {
        if (!forever) {
            durations.clear();
        }
        MenuView.section(plugin, KEY).getStringList("durations").stream()
                .map(DurationUtil::parse).filter(millis -> millis > 0).forEach(durations::add);
        if (durations.isEmpty()) {
            durations.add(DurationUtil.parse("10m"));
        }
        return this;
    }

    void open(Player viewer) {
        MenuView view = new MenuView(plugin, KEY, new MessageUtil.PlaceholderBuilder().addSafe("name", name).build());
        draw(view);
        view.open(viewer);
    }

    private void draw(MenuView view) {
        Map<String, String> placeholders = new MessageUtil.PlaceholderBuilder()
                .addSafe("name", name).add("size", size == null ? "-" : String.valueOf(size)).build();

        view.clear();
        view.button("current", placeholders, null);
        ConfigurationSection buttons = MenuView.section(plugin, KEY + ".buttons");
        for (String id : buttons.getKeys(false)) {
            boolean preset = buttons.contains(id + ".set");
            double value = buttons.getDouble(id + (preset ? ".set" : ".add"));
            boolean chosen = preset && size != null && limit(value) == size;
            view.button("buttons." + id, null, placeholders, chosen, (player, click) -> {
                size = limit(preset ? value : (size == null ? 1.0 : size) + value);
                apply(player);
                if (preset) {
                    back.accept(player);
                } else {
                    draw(view);
                }
            });
        }
        view.button("type", placeholders, (player, click) -> type(player));
        if (onRemove != null && size != null) {
            view.button("none", placeholders, (player, click) -> {
                onRemove.accept(player);
                back.accept(player);
            });
        }
        if (onDelete != null) {
            view.button("delete", placeholders, (player, click) -> onDelete.accept(player));
        }
        if (durations.size() > 1) {
            drawDuration(view);
        }
        view.back(back);
    }

    private void drawDuration(MenuView view) {
        view.button("duration", "choice", view.options(durations.stream().map(this::describe).toList(), duration),
                durations.get(duration) != FOREVER, (player, click) -> {
                    duration = Math.floorMod(duration + (click.isRightClick() ? -1 : 1), durations.size());
                    draw(view);
                });
    }

    private String describe(long millis) {
        return millis == FOREVER ? MenuView.section(plugin, "common.values").getString("forever", "")
                : DurationUtil.format(millis);
    }

    private void apply(Player player) {
        onChange.apply(player, size, durations.get(duration));
    }

    private void type(Player player) {
        plugin.getManagerHandler().getChatInputManager().request(player, "config-size-prompt", input -> {
            Double typed = parse(input);
            if (typed == null) {
                MessageUtil.sendMessage(player, "config-invalid-size");
                open(player);
                return;
            }
            size = typed;
            apply(player);
            back.accept(player);
        }, () -> open(player));
    }

    // Null when it is not a number in range. NaN fails the range check too.
    static Double parse(String input) {
        try {
            double size = Double.parseDouble(input.trim().replace(',', '.'));
            return size >= SizeManager.MIN_SIZE && size <= SizeManager.MAX_SIZE ? size : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // In range and without floating point leftovers (0.30000000000000004).
    static double limit(double size) {
        double rounded = BigDecimal.valueOf(size).setScale(4, RoundingMode.HALF_UP).doubleValue();
        return Math.clamp(rounded, SizeManager.MIN_SIZE, SizeManager.MAX_SIZE);
    }
}
