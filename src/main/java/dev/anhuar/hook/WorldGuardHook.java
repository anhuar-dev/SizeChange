package dev.anhuar.hook;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector2;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedPolygonalRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionType;
import com.sk89q.worldguard.session.MoveType;
import com.sk89q.worldguard.session.Session;
import com.sk89q.worldguard.session.handler.Handler;
import dev.anhuar.SizeChange;
import dev.anhuar.model.Region;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

// The only class that touches WorldGuard, and it only ever reads from it.
// Instantiated by SizeChange.onEnable only when WorldGuard is installed.
public class WorldGuardHook implements RegionHook {

    private final BoundaryHandler.Factory factory;

    public WorldGuardHook(SizeChange plugin) {
        this.factory = new BoundaryHandler.Factory(plugin);
    }

    // Registered even while REGIONS.WORLDGUARD is false: WorldGuard gives handlers
    // to a player only when they join, so it could not be turned on later.
    @Override
    public void enable() {
        WorldGuard.getInstance().getPlatform().getSessionManager().registerHandler(factory, null);
    }

    @Override
    public void disable() {
        WorldGuard.getInstance().getPlatform().getSessionManager().unregisterHandler(factory);
    }

    // A direct spatial query, not the player's WorldGuard session, so it is
    // correct right after a join or teleport, before the session is rebuilt.
    @Override
    public List<Match> matchesAt(Player player) {
        var location = player.getLocation();
        RegionManager regions = regionsOf(location.getWorld());
        return regions == null ? List.of() : matches(regions.getApplicableRegions(
                BlockVector3.at(location.getBlockX(), location.getBlockY(), location.getBlockZ())));
    }

    @Override
    public boolean regionExists(String name) {
        for (World world : Bukkit.getWorlds()) {
            RegionManager regions = regionsOf(world);
            if (regions != null && regions.hasRegion(name)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Collection<String> regionNames() {
        Set<String> names = new TreeSet<>();
        for (World world : Bukkit.getWorlds()) {
            RegionManager regions = regionsOf(world);
            if (regions == null) {
                continue;
            }
            for (ProtectedRegion region : regions.getRegions().values()) {
                if (region.getType() != RegionType.GLOBAL) {
                    names.add(region.getId());
                }
            }
        }
        return names;
    }

    @Override
    public List<Region> copy(String name) {
        List<Region> copies = new ArrayList<>(1);
        for (World world : Bukkit.getWorlds()) {
            RegionManager regions = regionsOf(world);
            ProtectedRegion region = regions == null ? null : regions.getRegion(name);
            if (region != null && region.getType() != RegionType.GLOBAL) {
                copies.add(copy(region, world.getName()));
            }
        }
        return copies;
    }

    private static Region copy(ProtectedRegion region, String world) {
        BlockVector3 min = region.getMinimumPoint();
        BlockVector3 max = region.getMaximumPoint();
        if (region instanceof ProtectedPolygonalRegion) {
            List<BlockVector2> points = region.getPoints();
            return Region.polygon(region.getId(), world, min.y(), max.y(),
                    points.stream().mapToInt(BlockVector2::x).toArray(),
                    points.stream().mapToInt(BlockVector2::z).toArray(), region.getPriority());
        }
        return Region.box(region.getId(), world, min.x(), min.y(), min.z(), max.x(), max.y(), max.z(),
                region.getPriority());
    }

    private static RegionManager regionsOf(World world) {
        return WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
    }

    private static List<Match> matches(ApplicableRegionSet set) {
        if (set.size() == 0) {
            return List.of();
        }
        List<Match> matches = new ArrayList<>(set.size());
        for (ProtectedRegion region : set) {
            matches.add(new Match(region.getId(), region.getPriority()));
        }
        return matches;
    }

    private static final class BoundaryHandler extends Handler {

        private final SizeChange plugin;

        private BoundaryHandler(Session session, SizeChange plugin) {
            super(session);
            this.plugin = plugin;
        }

        // Resolves from the full destination set rather than from `entered` /
        // `exited`: leaving one region while still inside another must fall back
        // to that other region, not to the player's own size.
        @Override
        public boolean onCrossBoundary(LocalPlayer localPlayer, Location from, Location to,
                                       ApplicableRegionSet toSet, Set<ProtectedRegion> entered,
                                       Set<ProtectedRegion> exited, MoveType moveType) {
            var managers = plugin.getManagerHandler();
            Player player = Bukkit.getPlayer(localPlayer.getUniqueId());
            if (player != null && managers.getRegionManager().usesWorldGuard()) {
                String world = BukkitAdapter.adapt(to).getWorld().getName();
                managers.getOverrideManager().onRegionChange(player, managers.getRegionManager().resolve(
                        world, to.getBlockX(), to.getBlockY(), to.getBlockZ(), matches(toSet)), world);
            }
            return true;
        }

        private static final class Factory extends Handler.Factory<BoundaryHandler> {

            private final SizeChange plugin;

            private Factory(SizeChange plugin) {
                this.plugin = plugin;
            }

            @Override
            public BoundaryHandler create(Session session) {
                return new BoundaryHandler(session, plugin);
            }
        }
    }
}
