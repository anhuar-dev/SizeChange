package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import dev.anhuar.hook.RegionHook;
import dev.anhuar.model.Region;
import dev.anhuar.util.Tasks;
import lombok.Getter;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

// Everything about regions goes through here, wherever they come from:
//   - where they are: RegionStore (own, always on) + RegionHook (WorldGuard, when
//     REGIONS.WORLDGUARD is true and it is installed)
//   - what size they force: DENY-REGION / SIZE-REGION in setting.yml, by name
//
// An own region hides WorldGuard's region of the same name in the same world.
// That is what makes an imported region independent from the original.
public class RegionManager {

    private static final Comparator<RegionHook.Match> HIGHEST_FIRST =
            Comparator.comparingInt(RegionHook.Match::priority).reversed().thenComparing(RegionHook.Match::name);

    private final SizeChange plugin;

    @Getter
    private final RegionStore store;

    // Immutable snapshots swapped on reload, so lookups are lock-free.
    @Getter
    private volatile Set<String> denyRegions = Set.of();
    @Getter
    private volatile Map<String, Double> sizeRegions = Map.of();

    private volatile boolean worldGuardEnabled;

    public RegionManager(SizeChange plugin) {
        this.plugin = plugin;
        this.store = new RegionStore(plugin.getLogger(), plugin.getDataFolder().toPath().resolve("regions.yml"));
        reload();
    }

    public void reload() {
        store.load();
        reloadRules();
        plugin.getLogger().info("Loaded " + store.all().size() + " own regions, " + denyRegions.size()
                + " deny rules and " + sizeRegions.size() + " size rules (WorldGuard "
                + (usesWorldGuard() ? "on" : isWorldGuardInstalled() ? "off" : "not installed") + ")");
    }

    // Only what is in setting.yml.
    public void reloadRules() {
        var config = plugin.getSetting().getConfig();
        worldGuardEnabled = config.getBoolean("REGIONS.WORLDGUARD", true);
        denyRegions = Set.copyOf(config.getStringList("DENY-REGION"));
        sizeRegions = readSizes(config.getConfigurationSection("SIZE-REGION"));
    }

    // ---- WorldGuard -----------------------------------------------------

    public boolean isWorldGuardInstalled() {
        return plugin.getRegionHook() != RegionHook.NONE;
    }

    public boolean usesWorldGuard() {
        return worldGuardEnabled && isWorldGuardInstalled();
    }

    public void setWorldGuardEnabled(boolean enabled) {
        plugin.getSetting().set("REGIONS.WORLDGUARD", enabled);
        plugin.getSetting().save();
        reloadRules();
        plugin.getManagerHandler().getOverrideManager().recheckAll();
    }

    private RegionHook hook() {
        return usesWorldGuard() ? plugin.getRegionHook() : RegionHook.NONE;
    }

    // ---- Lookups --------------------------------------------------------

    // Names of the regions the player stands in, most important first. Player's
    // thread only.
    public List<String> at(Player player) {
        Location at = player.getLocation();
        return resolve(at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(), hook().matchesAt(player));
    }

    // Same for any place, given what WorldGuard has there.
    public List<String> resolve(String world, int x, int y, int z, List<RegionHook.Match> worldGuard) {
        List<Region> own = store.at(world, x, y, z);
        if (own.isEmpty() && worldGuard.isEmpty()) {
            return List.of();
        }

        List<RegionHook.Match> matches = new ArrayList<>(own.size() + worldGuard.size());
        for (Region region : own) {
            matches.add(new RegionHook.Match(region.name(), region.priority()));
        }
        for (RegionHook.Match match : worldGuard) {
            if (!store.has(world, match.name())) {
                matches.add(match);
            }
        }
        // The name breaks ties, so the result never changes between two lookups.
        matches.sort(HIGHEST_FIRST);
        return matches.stream().map(RegionHook.Match::name).toList();
    }

    // Own regions are found by looking, not by an event. On Folia WorldGuard needs
    // it too: a teleport inside one of Folia's threaded regions fires no event.
    public boolean needsPolling() {
        return !store.isEmpty() || (Tasks.isFolia() && usesWorldGuard());
    }

    public boolean exists(String name) {
        return !store.named(name).isEmpty() || hook().regionExists(name);
    }

    public Collection<String> names() {
        Set<String> names = new TreeSet<>(hook().regionNames());
        store.all().forEach(region -> names.add(region.name()));
        return names;
    }

    // ---- Rules ----------------------------------------------------------

    // The size this region forces, or null if it forces none. Deny beats size.
    public Double getOverrideSize(String name) {
        return denyRegions.contains(name) ? Double.valueOf(1.0) : sizeRegions.get(name);
    }

    // At most one rule per region: setting one replaces the other kind.
    public void setDeny(String name) {
        writeRule(name, true, null);
    }

    public void setSize(String name, double size) {
        writeRule(name, false, size);
    }

    public void clearRule(String name) {
        writeRule(name, false, null);
    }

    private void writeRule(String name, boolean deny, Double size) {
        var setting = plugin.getSetting();
        List<String> denied = new ArrayList<>(setting.getConfig().getStringList("DENY-REGION"));
        denied.removeIf(name::equals);
        if (deny) {
            denied.add(name);
        }
        setting.set("DENY-REGION", denied);
        setting.set("SIZE-REGION." + name, size);
        setting.save();
        reloadRules();
        plugin.getManagerHandler().getOverrideManager().recheckAll();
    }

    // Deletes an own region and its size. If WorldGuard has one with that name in
    // use, it takes over and keeps the size. False if the file cannot be saved.
    public boolean delete(String name) {
        if (!store.remove(name)) {
            return false;
        }
        if (exists(name)) {
            plugin.getManagerHandler().getOverrideManager().recheckAll();
        } else {
            clearRule(name);
        }
        return true;
    }

    static Map<String, Double> readSizes(ConfigurationSection section) {
        if (section == null) {
            return Map.of();
        }
        Map<String, Double> sizes = new HashMap<>();
        for (String key : section.getKeys(false)) {
            sizes.put(key, section.getDouble(key, 1.0));
        }
        return Map.copyOf(sizes);
    }
}
