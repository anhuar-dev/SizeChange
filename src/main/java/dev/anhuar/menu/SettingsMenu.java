package dev.anhuar.menu;

import dev.anhuar.SizeChange;
import dev.anhuar.util.MessageUtil;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

// The combat and effects screens. Every item shows its value in setting.yml and
// changes it on click, saved and applied at once. How the items look is in
// menu.yml; what they do is here.
public class SettingsMenu {

    private final SizeChange plugin;
    private final String key;
    private final Runnable onChange;
    private final BiConsumer<SettingsMenu, MenuView> items;
    private final Consumer<Player> back;

    private SettingsMenu(SizeChange plugin, String key, Runnable onChange,
                         BiConsumer<SettingsMenu, MenuView> items, Consumer<Player> back) {
        this.plugin = plugin;
        this.key = key;
        this.onChange = onChange;
        this.items = items;
        this.back = back;
    }

    // ---- The two screens -------------------------------------------------

    public static SettingsMenu combat(SizeChange plugin, Consumer<Player> back) {
        return new SettingsMenu(plugin, "combat",
                () -> plugin.getManagerHandler().getCombatTagManager().reload(), (menu, view) -> {
            menu.number(view, "duration", "COMBAT.DURATION", 5, 3600, 5);
            menu.size(view, "size", "COMBAT.SIZE");
            menu.excludedRegions(view);
            menu.toggle(view, "actionbar", "COMBAT.DISPLAY.ACTIONBAR");
            menu.toggle(view, "bossbar", "COMBAT.DISPLAY.BOSSBAR");
            menu.toggle(view, "chat", "COMBAT.DISPLAY.CHAT");
        }, back);
    }

    // SizeAnimator reads these keys live, so there is nothing to reload.
    public static SettingsMenu effects(SizeChange plugin, Consumer<Player> back) {
        return new SettingsMenu(plugin, "effects", () -> { }, (menu, view) -> {
            menu.toggle(view, "animation", "ANIMATION.ENABLED");
            menu.effect(view, "sound", "EFFECTS.SOUND", "pick-sound", soundNames(), SettingsMenu::playSound);
            menu.effect(view, "particle", "EFFECTS.PARTICLE", "pick-particle", particleNames(), null);
            menu.choice(view, "shape", "EFFECTS.PARTICLE.STYLE", "HELIX", "AURA", "BURST");
        }, back);
    }

    public void open(Player viewer) {
        MenuView view = new MenuView(plugin, key, Map.of());
        draw(view);
        view.open(viewer);
    }

    private void draw(MenuView view) {
        view.clear();
        items.accept(this, view);
        view.back(back);
    }

    // ---- Kinds of setting -------------------------------------------------

    private void toggle(MenuView view, String item, String path) {
        boolean on = config().getBoolean(path);
        view.button("items." + item, "toggle", view.state(on), on, (player, click) -> {
            save(path, !on);
            draw(view);
        });
    }

    private void choice(MenuView view, String item, String path, String... options) {
        List<String> all = List.of(options);
        int current = all.indexOf(config().getString(path, "").toUpperCase(Locale.ROOT));
        view.button("items." + item, "choice", view.options(all, current), false, (player, click) -> {
            int step = click.isRightClick() ? -1 : 1;
            save(path, all.get(Math.floorMod(current + step, all.size())));
            draw(view);
        });
    }

    // Seconds.
    private void number(MenuView view, String item, String path, int min, int max, int step) {
        int current = config().getInt(path);
        view.button("items." + item, "number", new MessageUtil.PlaceholderBuilder()
                .add("value", current).add("step", step).build(), false, (player, click) -> {
            save(path, Math.clamp((long) current + (click.isRightClick() ? -step : step), min, max));
            draw(view);
        });
    }

    private void size(MenuView view, String item, String path) {
        double current = config().getDouble(path, 1.0);
        view.button("items." + item, "edit", MessageUtil.placeholder("value", String.valueOf(current)), false,
                (player, click) -> {
                    String name = MenuView.section(plugin, key).getString("size-title", "");
                    new SizeMenu(plugin, name, current, (clicker, size, duration) -> save(path, size), this::open).open(player);
                });
    }

    // A sound or particle: left click chooses which, right click turns it on or off.
    private void effect(MenuView view, String item, String path, String picker, List<String> values,
                        BiConsumer<Player, String> preview) {
        boolean on = config().getBoolean(path + ".ENABLED");
        String current = config().getString(path + ".NAME", "").toUpperCase(Locale.ROOT);
        view.button("items." + item, "module", new MessageUtil.PlaceholderBuilder(view.state(on))
                .addSafe("name", current).build(), on, (player, click) -> {
            if (click.isRightClick()) {
                save(path + ".ENABLED", !on);
                draw(view);
                return;
            }
            new PickerMenu(plugin, picker, values, current, (clicker, value) -> {
                save(path + ".NAME", value);
                open(clicker);
            }, preview, this::open).open(player);
        });
    }

    private void excludedRegions(MenuView view) {
        RulesMenu excluded = new RulesMenu(plugin, RulesMenu.Type.COMBAT_EXCLUDED, this::open);
        view.button("items.excluded-regions", "open",
                MessageUtil.placeholder("value", String.valueOf(excluded.count())), false,
                (player, click) -> excluded.open(player, 0));
    }

    private ConfigurationSection config() {
        return plugin.getSetting().getConfig();
    }

    private void save(String path, Object value) {
        plugin.getSetting().set(path, value);
        plugin.getSetting().save();
        onChange.run();
    }

    // ---- Sounds and particles ----------------------------------------------

    // Enum-style names, the way SizeAnimator reads them from setting.yml.
    private static volatile List<String> soundNames;
    private static volatile List<String> particleNames;

    @SuppressWarnings({"deprecation", "removal"})
    private static List<String> soundNames() {
        if (soundNames == null) {
            soundNames = Arrays.stream(Sound.values()).map(Sound::name).sorted().toList();
        }
        return soundNames;
    }

    private static List<String> particleNames() {
        if (particleNames == null) {
            particleNames = Arrays.stream(Particle.values()).map(Particle::name).sorted().toList();
        }
        return particleNames;
    }

    @SuppressWarnings({"deprecation", "removal"})
    private static void playSound(Player player, String name) {
        player.playSound(player.getLocation(), Sound.valueOf(name), 1.0f, 1.0f);
    }
}
