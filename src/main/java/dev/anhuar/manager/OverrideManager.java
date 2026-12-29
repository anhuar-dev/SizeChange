package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import dev.anhuar.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Decides which size a player shows. Everything that can change it (commands,
// expiry, region/world changes, combat) records its own state first and then
// calls refresh(); no caller works out the size by itself.
//
//   combat tag > region > world > temporary size > permanent size
//
// The first three are overrides: visual only, never written to the database.
public class OverrideManager {

    public static final String BYPASS_PERMISSION = "sizechange.bypass";

    private final SizeChange plugin;
    // Override currently shown, per overridden player.
    private final Map<UUID, Double> overridden = new ConcurrentHashMap<>();

    public OverrideManager(SizeChange plugin) {
        this.plugin = plugin;
    }

    public boolean isOverridden(UUID uuid) {
        return overridden.containsKey(uuid);
    }

    // Re-applies the right size for where the player is now. Player's thread only.
    public void refresh(Player player, boolean animate) {
        apply(player, resolve(player, plugin.getManagerHandler().getRegionManager().at(player), player.getWorld().getName()), animate);
    }

    // Region boundary crossed. The player has not been moved yet, so the
    // destination is passed in instead of being read from the player.
    public void onRegionChange(Player player, List<String> regionIds, String worldName) {
        Double override = resolve(player, regionIds, worldName);
        if (Objects.equals(override, overridden.get(player.getUniqueId()))) {
            return; // Same result as before: leave any running animation alone.
        }
        apply(player, override, false);
    }

    // Same, for the place the player is in now. Player's thread only.
    public void recheckRegions(Player player) {
        onRegionChange(player, plugin.getManagerHandler().getRegionManager().at(player), player.getWorld().getName());
    }

    // After a rule, region or setting changed. Any thread.
    public void recheckAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Tasks.run(plugin, player, () -> recheckRegions(player));
        }
    }

    public void handleQuit(UUID uuid) {
        overridden.remove(uuid);
    }

    private Double resolve(Player player, List<String> regionIds, String worldName) {
        if (player.hasPermission(BYPASS_PERMISSION)) {
            return null;
        }

        var managers = plugin.getManagerHandler();
        CombatTagManager combat = managers.getCombatTagManager();
        if (combat.isTagged(player.getUniqueId())) {
            return combat.getCombatSize();
        }

        if (Module.REGIONS.isOn(plugin)) {
            for (String regionId : regionIds) {
                Double size = managers.getRegionManager().getOverrideSize(regionId);
                if (size != null) {
                    return size;
                }
            }
        }
        return Module.WORLDS.isOn(plugin) ? managers.getWorldManager().getOverrideSize(worldName) : null;
    }

    private void apply(Player player, Double override, boolean animate) {
        var managers = plugin.getManagerHandler();
        UUID uuid = player.getUniqueId();

        Double target = override;
        if (override != null) {
            overridden.put(uuid, override);
        } else {
            overridden.remove(uuid);
            target = ownSize(uuid);
            if (target == null) {
                return; // Data still loading; the join flow refreshes once it arrives.
            }
        }

        if (animate) {
            managers.getSizeAnimator().animateTo(player, target);
        } else {
            managers.getSizeAnimator().cancel(uuid);
            managers.getSizeManager().setSize(player, target);
        }
    }

    // Temporary size if one is running, otherwise permanent; null if not loaded.
    private Double ownSize(UUID uuid) {
        var temporary = plugin.getManagerHandler().getTemporarySizeManager().getTemporarySize(uuid);
        if (temporary != null && !temporary.isExpired()) {
            return temporary.getTemporarySize();
        }
        return plugin.getManagerHandler().getPlayerDataManager().getPermanentSize(uuid);
    }
}
