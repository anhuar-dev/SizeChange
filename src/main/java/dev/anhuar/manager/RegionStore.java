package dev.anhuar.manager;

import dev.anhuar.model.Region;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Logger;

// The plugin's own regions, kept in regions.yml. This holds only WHERE a region
// is; the size it forces is in setting.yml, see RegionManager.
//
// Lookups read an immutable snapshot, so they are lock-free from any thread.
public class RegionStore {

    private static final List<String> HEADER = List.of(
            "SizeChange's own regions. Written by /sizechange region ...; if you edit it by",
            "hand, run /sizechange reload afterwards. Bounds are block coordinates, inclusive.",
            "The size of each region is NOT here: see DENY-REGION / SIZE-REGION in setting.yml.");

    // World -> name -> region.
    private record Snapshot(Map<String, Map<String, Region>> byWorld, Map<String, Region[]> scan) {
        static Snapshot of(Collection<Region> regions) {
            Map<String, Map<String, Region>> byWorld = new TreeMap<>();
            for (Region region : regions) {
                byWorld.computeIfAbsent(region.world(), w -> new TreeMap<>()).put(region.name(), region);
            }
            Map<String, Region[]> scan = new TreeMap<>();
            byWorld.forEach((world, named) -> scan.put(world, named.values().toArray(Region[]::new)));
            return new Snapshot(byWorld, scan);
        }
    }

    private final Logger logger;
    private final Path file;

    private volatile Snapshot snapshot = Snapshot.of(List.of());
    // Entries that could not be read. Written back untouched on every save, so a
    // typo made by hand never costs the admin a region.
    private List<Map<?, ?>> unreadable = List.of();
    // The file has a syntax error: saving would wipe whatever is in it.
    private boolean broken;

    public RegionStore(Logger logger, Path file) {
        this.logger = logger;
        this.file = file;
    }

    public synchronized void load() {
        YamlConfiguration yaml = new YamlConfiguration();
        if (Files.exists(file)) {
            try {
                yaml.load(file.toFile());
            } catch (IOException | InvalidConfigurationException e) {
                broken = true;
                logger.severe("Could not read " + file.getFileName() + ", regions keep their last state and cannot "
                        + "be changed until it is fixed and /sizechange reload is run: " + e.getMessage());
                return;
            }
        }
        broken = false;

        List<Region> regions = new ArrayList<>();
        List<Map<?, ?>> bad = new ArrayList<>();
        for (Map<?, ?> entry : yaml.getMapList("regions")) {
            try {
                regions.add(read(entry));
            } catch (RuntimeException e) {
                bad.add(entry);
                logger.warning("Ignoring an invalid region in " + file.getFileName() + ": " + entry);
            }
        }
        unreadable = bad;
        snapshot = Snapshot.of(regions);
    }

    public boolean isEmpty() {
        return snapshot.scan.isEmpty();
    }

    public List<Region> all() {
        List<Region> regions = new ArrayList<>();
        snapshot.byWorld.values().forEach(named -> regions.addAll(named.values()));
        regions.sort(Comparator.comparing(Region::name).thenComparing(Region::world));
        return regions;
    }

    // The same name may exist once per world.
    public List<Region> named(String name) {
        List<Region> regions = new ArrayList<>(1);
        for (Map<String, Region> named : snapshot.byWorld.values()) {
            Region region = named.get(name);
            if (region != null) {
                regions.add(region);
            }
        }
        return regions;
    }

    public boolean has(String world, String name) {
        Map<String, Region> named = snapshot.byWorld.get(world);
        return named != null && named.containsKey(name);
    }

    public List<Region> at(String world, int x, int y, int z) {
        Region[] candidates = snapshot.scan.get(world);
        if (candidates == null) {
            return List.of();
        }
        List<Region> found = null;
        for (Region region : candidates) {
            if (region.contains(x, y, z)) {
                if (found == null) {
                    found = new ArrayList<>(2);
                }
                found.add(region);
            }
        }
        return found == null ? List.of() : found;
    }

    // Adds the regions, replacing any with the same world and name. Returns false,
    // changing nothing, when the file could not be written.
    public synchronized boolean put(Collection<Region> regions) {
        List<Region> updated = all();
        for (Region region : regions) {
            updated.removeIf(old -> old.name().equals(region.name()) && old.world().equals(region.world()));
            updated.add(region);
        }
        return save(updated);
    }

    public synchronized boolean remove(String name) {
        List<Region> updated = all();
        updated.removeIf(region -> region.name().equals(name));
        return save(updated);
    }

    private boolean save(List<Region> regions) {
        if (broken) {
            logger.warning(file.getFileName() + " has errors; fix it and run /sizechange reload before changing regions");
            return false;
        }
        regions.sort(Comparator.comparing(Region::name).thenComparing(Region::world));
        List<Map<?, ?>> entries = new ArrayList<>();
        regions.forEach(region -> entries.add(write(region)));
        entries.addAll(unreadable);

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(HEADER);
        yaml.set("regions", entries);
        try {
            // Through a second file, so a crash can never leave half a file behind.
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(temporary, yaml.saveToString());
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            logger.severe("Could not save " + file.getFileName() + ": " + e.getMessage());
            return false;
        }
        snapshot = Snapshot.of(regions);
        return true;
    }

    private static Map<String, Object> write(Region region) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("name", region.name());
        entry.put("world", region.world());
        entry.put("priority", region.priority());
        if (region.isPolygon()) {
            entry.put("min-y", region.minY());
            entry.put("max-y", region.maxY());
            List<String> points = new ArrayList<>();
            for (int i = 0; i < region.xs().length; i++) {
                points.add(region.xs()[i] + " " + region.zs()[i]);
            }
            entry.put("points", points);
        } else {
            entry.put("min", region.minX() + " " + region.minY() + " " + region.minZ());
            entry.put("max", region.maxX() + " " + region.maxY() + " " + region.maxZ());
        }
        return entry;
    }

    private static Region read(Map<?, ?> entry) {
        String name = String.valueOf(entry.get("name"));
        String world = entry.get("world").toString();
        if (!Region.isValidName(name)) {
            throw new IllegalArgumentException("invalid name");
        }
        int priority = entry.get("priority") instanceof Number number ? number.intValue() : 0;

        if (entry.get("points") instanceof List<?> points) {
            int[] xs = new int[points.size()];
            int[] zs = new int[points.size()];
            for (int i = 0; i < xs.length; i++) {
                int[] point = numbers(points.get(i), 2);
                xs[i] = point[0];
                zs[i] = point[1];
            }
            return Region.polygon(name, world, ((Number) entry.get("min-y")).intValue(),
                    ((Number) entry.get("max-y")).intValue(), xs, zs, priority);
        }
        int[] min = numbers(entry.get("min"), 3);
        int[] max = numbers(entry.get("max"), 3);
        return Region.box(name, world, min[0], min[1], min[2], max[0], max[1], max[2], priority);
    }

    private static int[] numbers(Object value, int count) {
        int[] parsed = Arrays.stream(value.toString().trim().split("\\s+")).mapToInt(Integer::parseInt).toArray();
        if (parsed.length != count) {
            throw new IllegalArgumentException("expected " + count + " numbers");
        }
        return parsed;
    }
}
