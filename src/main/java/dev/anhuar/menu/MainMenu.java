package dev.anhuar.menu;

import dev.anhuar.SizeChange;
import dev.anhuar.manager.Module;
import dev.anhuar.util.MessageUtil;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

// /sizechange: one button per module. Left click opens it, right click turns it on or off.
public class MainMenu {

    public static final String PERMISSION = "sizechange.config";

    private final SizeChange plugin;

    public MainMenu(SizeChange plugin) {
        this.plugin = plugin;
    }

    // Someone who may only see the players gets that list. False if they may see
    // nothing.
    public boolean open(Player viewer) {
        if (!viewer.hasPermission(PERMISSION)) {
            if (!viewer.hasPermission(PlayerListMenu.PERMISSION)) {
                return false;
            }
            new PlayerListMenu(plugin, null).open(viewer, 0);
            return true;
        }
        MenuView view = new MenuView(plugin, "main", Map.of());
        draw(view, viewer);
        view.open(viewer);
        return true;
    }

    private void draw(MenuView view, Player viewer) {
        view.clear();
        if (viewer.hasPermission(PlayerListMenu.PERMISSION)) {
            view.button("players", "open", MessageUtil.placeholder("players",
                    String.valueOf(plugin.getServer().getOnlinePlayers().size())), false,
                    (player, click) -> new PlayerListMenu(plugin, this::open).open(player, 0));
        }
        module(view, Module.REGIONS, player ->
                new RulesMenu(plugin, RulesMenu.Type.REGIONS, this::open).open(player, 0));
        module(view, Module.WORLDS, player ->
                new RulesMenu(plugin, RulesMenu.Type.WORLDS, this::open).open(player, 0));
        module(view, Module.COMBAT, player -> SettingsMenu.combat(plugin, this::open).open(player));
        module(view, Module.EFFECTS, player -> SettingsMenu.effects(plugin, this::open).open(player));
        view.close();
    }

    private void module(MenuView view, Module module, Consumer<Player> open) {
        boolean on = module.isOn(plugin);
        view.button(module.name().toLowerCase(Locale.ROOT), "module", view.state(on), on, (player, click) -> {
            if (click.isRightClick()) {
                module.toggle(plugin);
                draw(view, player);
            } else {
                open.accept(player);
            }
        });
    }
}
