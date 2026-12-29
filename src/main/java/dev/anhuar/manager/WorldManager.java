package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

// DENY-WORLD / SIZE-WORLD from setting.yml: the world-level counterpart of
// RegionManager. A region the player stands in always wins over the world.
public class WorldManager {

    private final SizeChange plugin;

    @Getter
    private volatile Set<String> denyWorlds = Set.of();

    @Getter
    private volatile Map<String, Double> sizeWorlds = Map.of();

    public WorldManager(SizeChange plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        var config = plugin.getSetting().getConfig();
        denyWorlds = Set.copyOf(config.getStringList("DENY-WORLD"));
        sizeWorlds = RegionManager.readSizes(config.getConfigurationSection("SIZE-WORLD"));

        plugin.getLogger().info("Loaded " + denyWorlds.size() + " deny worlds and "
                + sizeWorlds.size() + " size worlds");
    }

    // The size this world forces, or null if it forces none. Deny beats size.
    public Double getOverrideSize(String worldName) {
        return denyWorlds.contains(worldName) ? Double.valueOf(1.0) : sizeWorlds.get(worldName);
    }

    // At most one rule per world: setting one replaces the other kind.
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
        List<String> denied = new ArrayList<>(setting.getConfig().getStringList("DENY-WORLD"));
        denied.removeIf(name::equals);
        if (deny) {
            denied.add(name);
        }
        setting.set("DENY-WORLD", denied);
        setting.set("SIZE-WORLD." + name, size);
        setting.save();
        reload();
        plugin.getManagerHandler().getOverrideManager().recheckAll();
    }
}
