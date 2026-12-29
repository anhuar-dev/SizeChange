package dev.anhuar.hook;

import dev.anhuar.model.Region;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;

// Regions of another plugin, without exposing any WorldGuard type. WorldGuard is
// optional, so nothing outside WorldGuardHook may reference com.sk89q classes.
// Ask RegionManager, not this: it also knows the plugin's own regions.
public interface RegionHook {

    record Match(String name, int priority) {
    }

    RegionHook NONE = new RegionHook() {
    };

    // Regions the player stands in, in any order. Player's thread only.
    default List<Match> matchesAt(Player player) {
        return List.of();
    }

    default boolean regionExists(String name) {
        return false;
    }

    // Every region of every loaded world.
    default Collection<String> regionNames() {
        return List.of();
    }

    // Copies of the region with that name, one per world that has it.
    default List<Region> copy(String name) {
        return List.of();
    }

    default void enable() {
    }

    default void disable() {
    }
}
