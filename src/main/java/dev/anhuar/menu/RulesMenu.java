package dev.anhuar.menu;

import dev.anhuar.SizeChange;
import dev.anhuar.manager.RegionManager;
import dev.anhuar.manager.SelectionManager;
import dev.anhuar.util.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

// Every region or world there is, with the size it gives: click one, choose the
// size, done. Those that have one come first. What setting.yml keeps as DENY-* and
// SIZE-* is one thing here: "deny" is simply size 1.0.
public class RulesMenu {

    public enum Type {
        REGIONS("regions"), WORLDS("worlds"),
        // Regions where hits do not start combat: only in the list or not.
        COMBAT_EXCLUDED("excluded-regions");

        private final String menu;

        Type(String menu) {
            this.menu = menu;
        }
    }

    private static final String EXCLUDED = "COMBAT.EXCLUDED-REGIONS";

    private final SizeChange plugin;
    private final Type type;
    private final Consumer<Player> back;
    private String search = "";

    public RulesMenu(SizeChange plugin, Type type, Consumer<Player> back) {
        this.plugin = plugin;
        this.type = type;
        this.back = back;
    }

    int count() {
        return rules().size();
    }

    public void open(Player viewer, int wantedPage) {
        Map<String, Double> rules = rules();
        Collection<String> known = known();
        List<String> names = new ArrayList<>(MenuView.filter(rules.keySet(), search));
        MenuView.filter(new TreeSet<>(known), search).stream()
                .filter(name -> !rules.containsKey(name)).forEach(names::add);

        int pageSize = MenuView.pageSize(plugin, type.menu);
        int total = MenuView.totalPages(names.size(), pageSize);
        int page = Math.clamp(wantedPage, 0, total - 1);

        MenuView view = new MenuView(plugin, type.menu, MenuView.pagePlaceholders(page, total));
        List<Integer> slots = view.contentSlots();
        int index = 0;
        for (String name : MenuView.pageOf(names, page, pageSize)) {
            Double size = rules.get(name);
            boolean set = size != null;
            Map<String, String> placeholders = placeholders(name, size);
            view.set(slots.get(index++),
                    view.entry(!set ? "entry-none" : known.contains(name) ? "entry" : "entry-missing",
                            type == Type.COMBAT_EXCLUDED ? "toggle" : set ? "rule" : "edit", placeholders, set),
                    (player, click) -> {
                        if (type == Type.COMBAT_EXCLUDED) {
                            save(name, set ? null : 1.0);
                            open(player, page);
                        } else if (click.isRightClick() && set) {
                            save(name, null);
                            open(player, page);
                        } else {
                            chooseSize(player, name, page);
                        }
                    });
        }
        if (names.isEmpty()) {
            view.button("empty", Map.of(), null);
        }

        view.back(back);
        view.pages(page, total, this::open);
        if (total > 1 || !search.isEmpty()) {
            view.search(search, player -> open(player, page), (player, text) -> {
                search = text;
                open(player, 0);
            });
        }
        if (type == Type.REGIONS) {
            regionButtons(view, viewer, page);
        }
        view.open(viewer);
    }

    private void regionButtons(MenuView view, Player viewer, int page) {
        if (viewer.hasPermission(SelectionManager.PERMISSION)) {
            view.button("new", "open", Map.of(), false, (player, click) -> {
                player.closeInventory();
                plugin.getManagerHandler().getSelectionManager().giveWand(player);
            });
        }
        RegionManager regions = regions();
        if (regions.isWorldGuardInstalled()) {
            boolean on = regions.usesWorldGuard();
            view.button("worldguard", "toggle", view.state(on), on, (player, click) -> {
                regions.setWorldGuardEnabled(!on);
                open(player, page);
            });
        }
    }

    // The size menu of one region or world. Also opened right after creating one.
    public void chooseSize(Player viewer, String name, int page) {
        SizeMenu menu = new SizeMenu(plugin, name, rules().get(name),
                (player, size, duration) -> {
                    // Bukkit reads a dot in a key as a sub-section, so it cannot be stored.
                    // Lists have no such problem: normal size works for any name.
                    if (size != 1.0 && name.contains(".")) {
                        MessageUtil.sendMessage(player, "config-invalid-name");
                    } else {
                        save(name, size);
                    }
                }, player -> open(player, page))
                .removable(player -> save(name, null));
        if (type == Type.REGIONS && !regions().getStore().named(name).isEmpty()
                && viewer.hasPermission(SelectionManager.PERMISSION)) {
            menu.deletable(player -> confirmDelete(player, name, page));
        }
        menu.open(viewer);
    }

    // The only thing that asks first: a deleted region cannot be brought back.
    private void confirmDelete(Player viewer, String name, int page) {
        MenuView view = new MenuView(plugin, "confirm-delete", placeholders(name, null));
        view.button("cancel", Map.of(), (player, click) -> chooseSize(player, name, page));
        view.button("confirm", Map.of(), (player, click) -> {
            if (!regions().delete(name)) {
                MessageUtil.sendMessage(player, "region-save-failed");
            }
            open(player, page);
        });
        view.open(viewer);
    }

    // ---- Data -----------------------------------------------------------

    private RegionManager regions() {
        return plugin.getManagerHandler().getRegionManager();
    }

    // Name -> size, sorted by name.
    private Map<String, Double> rules() {
        var worlds = plugin.getManagerHandler().getWorldManager();
        Map<String, Double> rules = new TreeMap<>();
        switch (type) {
            case REGIONS -> {
                rules.putAll(regions().getSizeRegions());
                regions().getDenyRegions().forEach(name -> rules.put(name, 1.0));
            }
            case WORLDS -> {
                rules.putAll(worlds.getSizeWorlds());
                worlds.getDenyWorlds().forEach(name -> rules.put(name, 1.0));
            }
            case COMBAT_EXCLUDED -> plugin.getSetting().getConfig().getStringList(EXCLUDED)
                    .forEach(name -> rules.put(name, 1.0));
        }
        return rules;
    }

    // The regions or worlds that exist right now.
    private Collection<String> known() {
        return type == Type.WORLDS
                ? Bukkit.getWorlds().stream().map(World::getName).toList()
                : regions().names();
    }

    // Null removes the size.
    private void save(String name, Double size) {
        var worlds = plugin.getManagerHandler().getWorldManager();
        switch (type) {
            case REGIONS -> {
                if (size == null) {
                    regions().clearRule(name);
                } else if (size == 1.0) {
                    regions().setDeny(name);
                } else {
                    regions().setSize(name, size);
                }
            }
            case WORLDS -> {
                if (size == null) {
                    worlds.clearRule(name);
                } else if (size == 1.0) {
                    worlds.setDeny(name);
                } else {
                    worlds.setSize(name, size);
                }
            }
            case COMBAT_EXCLUDED -> {
                List<String> names = new ArrayList<>(plugin.getSetting().getConfig().getStringList(EXCLUDED));
                names.removeIf(name::equals);
                if (size != null) {
                    names.add(name);
                }
                plugin.getSetting().set(EXCLUDED, names);
                plugin.getSetting().save();
                plugin.getManagerHandler().getCombatTagManager().reload();
            }
        }
    }

    private static Map<String, String> placeholders(String name, Double size) {
        return new MessageUtil.PlaceholderBuilder()
                .addSafe("name", name).add("size", size == null ? "-" : String.valueOf(size)).build();
    }
}
