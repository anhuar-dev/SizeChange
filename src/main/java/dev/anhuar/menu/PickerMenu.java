package dev.anhuar.menu;

import dev.anhuar.SizeChange;
import dev.anhuar.util.MessageUtil;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

// Pick one name from a long list, with a search: sounds and particles.
class PickerMenu {

    private final SizeChange plugin;
    private final String key;
    private final List<String> values;
    private final String current;
    private final BiConsumer<Player, String> onPick;
    private final BiConsumer<Player, String> onPreview;    // right click; null for none
    private final Consumer<Player> back;
    private String search = "";

    PickerMenu(SizeChange plugin, String key, List<String> values, String current,
               BiConsumer<Player, String> onPick, BiConsumer<Player, String> onPreview, Consumer<Player> back) {
        this.plugin = plugin;
        this.key = key;
        this.values = values;
        this.current = current;
        this.onPick = onPick;
        this.onPreview = onPreview;
        this.back = back;
    }

    // On the page of the current value.
    void open(Player viewer) {
        int index = Math.max(0, MenuView.filter(values, search).indexOf(current));
        open(viewer, index / MenuView.pageSize(plugin, key));
    }

    private void open(Player viewer, int wantedPage) {
        List<String> found = MenuView.filter(values, search);
        int pageSize = MenuView.pageSize(plugin, key);
        int total = MenuView.totalPages(found.size(), pageSize);
        int page = Math.clamp(wantedPage, 0, total - 1);

        MenuView view = new MenuView(plugin, key, MenuView.pagePlaceholders(page, total));
        List<Integer> slots = view.contentSlots();
        int index = 0;
        for (String value : MenuView.pageOf(found, page, pageSize)) {
            view.set(slots.get(index++),
                    view.entry("entry", onPreview != null ? "pick-preview" : "edit",
                            new MessageUtil.PlaceholderBuilder().addSafe("name", value).build(), value.equals(current)),
                    (player, click) -> {
                        if (onPreview != null && click.isRightClick()) {
                            onPreview.accept(player, value);
                        } else {
                            onPick.accept(player, value);
                        }
                    });
        }
        if (found.isEmpty()) {
            view.button("empty", Map.of(), null);
        }

        view.back(back);
        view.pages(page, total, this::open);
        view.search(search, player -> open(player, page), (player, text) -> {
            search = text;
            open(player, 0);
        });
        view.open(viewer);
    }
}
