package dev.anhuar.menu;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.anhuar.SizeChange;
import dev.anhuar.model.TemporarySizeData;
import dev.anhuar.util.DurationUtil;
import dev.anhuar.util.MessageUtil;
import dev.anhuar.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

// The online players: left click chooses a size, right click goes back to normal.
public class PlayerListMenu {

    public static final String PERMISSION = "sizechange.list";

    private static final String SET = "sizechange.permanent.set";
    private static final String SET_TEMPORARY = "sizechange.temporary.set";
    private static final String RESET = "sizechange.permanent.reset";
    private static final String KEY = "players";

    private final SizeChange plugin;
    private final Consumer<Player> back;    // null when there is nowhere to go back to

    PlayerListMenu(SizeChange plugin, Consumer<Player> back) {
        this.plugin = plugin;
        this.back = back;
    }

    public void open(Player viewer, int wantedPage) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        online.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));

        int pageSize = MenuView.pageSize(plugin, KEY);
        int total = MenuView.totalPages(online.size(), pageSize);
        int page = Math.clamp(wantedPage, 0, total - 1);

        boolean canSet = viewer.hasPermission(SET) || viewer.hasPermission(SET_TEMPORARY);
        MenuView view = new MenuView(plugin, KEY, MenuView.pagePlaceholders(page, total));
        List<Integer> slots = view.contentSlots();
        int index = 0;
        for (Player target : MenuView.pageOf(online, page, pageSize)) {
            view.set(slots.get(index++), head(view, target, canSet), (player, click) -> {
                if (!click.isRightClick()) {
                    chooseSize(player, target, page);
                } else if (player.hasPermission(RESET)) {
                    apply(player, target, 1.0, 0);
                    open(player, page);
                }
            });
        }

        if (back != null) {
            view.back(back);
        } else {
            view.close();
        }
        view.pages(page, total, this::open);
        view.open(viewer);
    }

    private void chooseSize(Player viewer, Player target, int page) {
        boolean forever = viewer.hasPermission(SET);
        boolean timed = viewer.hasPermission(SET_TEMPORARY);
        if (!forever && !timed) {
            return;
        }
        var managers = plugin.getManagerHandler();
        TemporarySizeData temporary = managers.getTemporarySizeManager().getTemporarySize(target.getUniqueId());
        Double current = temporary != null ? Double.valueOf(temporary.getTemporarySize())
                : managers.getPlayerDataManager().getPermanentSize(target.getUniqueId());

        SizeMenu menu = new SizeMenu(plugin, target.getName(), current,
                (player, size, duration) -> apply(player, target, size, duration), player -> open(player, page));
        if (timed) {
            menu.timed(forever);
        }
        menu.open(viewer);
    }

    private void apply(Player viewer, Player target, double size, long duration) {
        if (!target.isOnline()) {
            MessageUtil.sendMessage(viewer, "player-not-found", MessageUtil.placeholder("player", target.getName()));
            return;
        }
        var managers = plugin.getManagerHandler();
        Tasks.run(plugin, target, () -> {
            boolean done;
            if (duration > 0) {
                done = managers.getTemporarySizeManager().set(target, size, duration);
            } else {
                done = managers.getPlayerDataManager().setPermanentSize(target.getUniqueId(), size);
                if (done) {
                    managers.getOverrideManager().refresh(target, true);
                }
            }
            if (!done) {
                MessageUtil.sendMessage(viewer, "error-loading-data");
            }
        });
    }

    // Memory only. The viewer's thread does not own the listed players on Folia,
    // so nothing here may read their entity state.
    private ItemStack head(MenuView view, Player target, boolean canSet) {
        UUID uuid = target.getUniqueId();
        var players = plugin.getManagerHandler().getPlayerDataManager();
        Double size = players.getPermanentSize(uuid);
        TemporarySizeData temporary = plugin.getManagerHandler().getTemporarySizeManager().getTemporarySize(uuid);

        var placeholders = new MessageUtil.PlaceholderBuilder()
                .add("player", target.getName())
                .add("size", size != null ? size : 1.0);
        if (temporary != null) {
            placeholders.add("temp_size", temporary.getTemporarySize())
                    .add("remaining", DurationUtil.format(temporary.getRemainingTime()));
        }

        ItemStack item = view.entry(temporary != null ? "player-temporary" : "player",
                canSet ? "player" : null, placeholders.build(), false);
        PlayerProfile profile = players.getProfile(uuid);
        if (profile != null) {
            item.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(profile));
        }
        return item;
    }
}
