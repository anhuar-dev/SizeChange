package dev.anhuar.util;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.function.Consumer;

// Single entry point for scheduling. Uses only Paper's region-aware schedulers,
// which exist on Paper, Purpur, Pufferfish and Folia alike: on the first three
// they all run on the main thread, on Folia they run on the thread that owns the
// player. Never use Bukkit.getScheduler() in this plugin — Folia throws for it.
//
// Rule of thumb: anything that reads or changes a Player goes through run().
public final class Tasks {

    private static final boolean FOLIA = classExists("io.papermc.paper.threadedregions.RegionizedServer");

    private Tasks() {
    }

    public static boolean isFolia() {
        return FOLIA;
    }

    // True when the calling thread may touch this player's entity state.
    public static boolean owns(Player player) {
        return Bukkit.isOwnedByCurrentRegion(player);
    }

    // Reads are tolerated from any thread outside Folia (PlaceholderAPI
    // expansions are commonly evaluated async there).
    public static boolean canRead(Player player) {
        return !FOLIA || owns(player);
    }

    // Runs immediately if this thread already owns the player, otherwise on the
    // player's next tick. Returns false if the player is gone.
    public static boolean run(Plugin plugin, Player player, Runnable action) {
        if (owns(player)) {
            action.run();
            return true;
        }
        return later(plugin, player, 1L, action);
    }

    // Same, but `retired` runs instead if the player leaves before the action does.
    // Neither runs when this returns false.
    public static boolean run(Plugin plugin, Player player, Runnable action, Runnable retired) {
        if (owns(player)) {
            action.run();
            return true;
        }
        return plugin.isEnabled() && player.getScheduler().execute(plugin, action, retired, 1L);
    }

    public static boolean later(Plugin plugin, Player player, long ticks, Runnable action) {
        return plugin.isEnabled() && player.getScheduler().execute(plugin, action, null, Math.max(1L, ticks));
    }

    // Repeats on the player's thread. `retired` runs instead if the player leaves.
    // Returns null when the player is already gone.
    public static ScheduledTask repeat(Plugin plugin, Player player, long periodTicks,
                                       Consumer<ScheduledTask> action, Runnable retired) {
        return player.getScheduler().runAtFixedRate(plugin, action, retired, 1L, periodTicks);
    }

    public static ScheduledTask repeatGlobal(Plugin plugin, long periodTicks, Runnable action) {
        return Bukkit.getGlobalRegionScheduler()
                .runAtFixedRate(plugin, task -> action.run(), periodTicks, periodTicks);
    }

    private static boolean classExists(String name) {
        try {
            Class.forName(name, false, Tasks.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
