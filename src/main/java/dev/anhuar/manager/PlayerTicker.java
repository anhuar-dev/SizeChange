package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import dev.anhuar.handler.ManagerHandler;
import dev.anhuar.util.Tasks;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// The plugin's only permanent repeating task. Twice a second it does a few map
// lookups per online player and hops to a player's own thread only when that
// player has something due: an expired temporary size or attribute modifier, or
// a combat countdown to update. It visits everyone while
// RegionManager.needsPolling() says regions have to be looked up.
public class PlayerTicker {

    private static final long PERIOD_TICKS = 10L;

    private final SizeChange plugin;
    private final ManagerHandler managers;
    private final ScheduledTask task;

    // A dead player's scheduler is paused until respawn. Without this, one more
    // task would pile up on it every period.
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

    public PlayerTicker(SizeChange plugin, ManagerHandler managers) {
        this.plugin = plugin;
        this.managers = managers;
        this.task = Tasks.repeatGlobal(plugin, PERIOD_TICKS, this::tick);
    }

    private void tick() {
        boolean pollRegions = managers.getRegionManager().needsPolling();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            if ((!pollRegions && !isDue(uuid)) || !inFlight.add(uuid)) {
                continue;
            }
            // The mark must go away even if the player leaves first, or they would
            // never be visited again, not even after rejoining.
            if (!Tasks.run(plugin, player, () -> tickPlayer(player), () -> inFlight.remove(uuid))) {
                inFlight.remove(uuid);
            }
        }
    }

    private boolean isDue(UUID uuid) {
        return managers.getCombatTagManager().isTracked(uuid)
                || managers.getTemporarySizeManager().isExpired(uuid)
                || managers.getAttributeModifierManager().hasExpired(uuid);
    }

    private void tickPlayer(Player player) {
        inFlight.remove(player.getUniqueId());
        managers.getCombatTagManager().tick(player);
        managers.getTemporarySizeManager().tick(player);
        managers.getAttributeModifierManager().tick(player);
        if (managers.getRegionManager().needsPolling()) {
            managers.getOverrideManager().recheckRegions(player);
        }
    }

    public void shutdown() {
        task.cancel();
    }
}
