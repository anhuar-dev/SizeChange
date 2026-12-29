package dev.anhuar.model;

import java.util.regex.Pattern;

// One region of the plugin's own system: a box, or a polygon with a height when
// xs/zs hold its corners (only imported regions are polygons). Every bound is an
// inclusive block coordinate, like in WorldGuard. Immutable.
public record Region(String name, String world,
                     int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                     int priority, int[] xs, int[] zs) {

    private static final int[] NONE = {};
    // The characters WorldGuard allows, so any imported name is valid. No dots:
    // names are also keys in setting.yml, where a dot means nesting.
    private static final Pattern NAME = Pattern.compile("[a-z0-9_,'\\-+/]+");

    public static boolean isValidName(String name) {
        return NAME.matcher(name).matches();
    }

    public static Region box(String name, String world, int x1, int y1, int z1, int x2, int y2, int z2, int priority) {
        return new Region(name, world,
                Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2),
                priority, NONE, NONE);
    }

    public static Region polygon(String name, String world, int minY, int maxY, int[] xs, int[] zs, int priority) {
        if (xs.length < 3 || xs.length != zs.length) {
            throw new IllegalArgumentException("a polygon needs at least 3 points");
        }
        int minX = xs[0], maxX = xs[0], minZ = zs[0], maxZ = zs[0];
        for (int i = 1; i < xs.length; i++) {
            minX = Math.min(minX, xs[i]);
            maxX = Math.max(maxX, xs[i]);
            minZ = Math.min(minZ, zs[i]);
            maxZ = Math.max(maxZ, zs[i]);
        }
        return new Region(name, world, minX, Math.min(minY, maxY), minZ, maxX, Math.max(minY, maxY), maxZ,
                priority, xs.clone(), zs.clone());
    }

    public Region withPriority(int newPriority) {
        return new Region(name, world, minX, minY, minZ, maxX, maxY, maxZ, newPriority, xs, zs);
    }

    public boolean isPolygon() {
        return xs.length > 0;
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ && y >= minY && y <= maxY
                && (xs.length == 0 || polygonContains(x, z));
    }

    // Ray casting; a point exactly on an edge counts as inside.
    private boolean polygonContains(int x, int z) {
        boolean inside = false;
        for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) {
            long cross = (long) (z - zs[j]) * (xs[i] - xs[j]) - (long) (x - xs[j]) * (zs[i] - zs[j]);
            if (cross == 0
                    && x >= Math.min(xs[i], xs[j]) && x <= Math.max(xs[i], xs[j])
                    && z >= Math.min(zs[i], zs[j]) && z <= Math.max(zs[i], zs[j])) {
                return true;
            }
            if ((zs[i] > z) != (zs[j] > z)
                    && x < (double) (xs[j] - xs[i]) * (z - zs[i]) / (zs[j] - zs[i]) + xs[i]) {
                inside = !inside;
            }
        }
        return inside;
    }
}
