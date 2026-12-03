package com.extantape.waycave.rebuild;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The box a rebuild clears and fills: the old cave's blocks and the new cave's, together. Inside the old cave's own
 * bounds any block is the cave's (the plugin built it and nobody can change it). Outside them the box should be empty
 * air, so any other block there is something that isn't the cave's, such as an admin's build, and the rebuild refuses
 * rather than clear it.
 */
public final class BoxCheck {
    private BoxCheck() {}

    /** A box in world blocks, inclusive at both ends. */
    public record Box(int x0, int y0, int z0, int x1, int y1, int z1) {
        public Box {
            if (x1 < x0 || y1 < y0 || z1 < z0) throw new IllegalArgumentException("a box's far corner is before its near one");
        }
        public int w() { return x1 - x0 + 1; }
        public int h() { return y1 - y0 + 1; }
        public int d() { return z1 - z0 + 1; }
        public long cells() { return (long) w() * h() * d(); }
        public boolean contains(int x, int y, int z) { return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1; }
        public Box union(Box o) {
            return new Box(Math.min(x0, o.x0), Math.min(y0, o.y0), Math.min(z0, o.z0), Math.max(x1, o.x1), Math.max(y1, o.y1), Math.max(z1, o.z1));
        }
        @Override public String toString() { return x0 + " " + y0 + " " + z0 + " to " + x1 + " " + y1 + " " + z1; }
    }

    /** Blocks that count as empty. */
    static final Set<String> EMPTY = Set.of("minecraft:air", "minecraft:cave_air", "minecraft:void_air");

    /** How many foreign blocks are named; the count covers the rest. */
    static final int NAMED = 5;

    /**
     * The old cave's bounds in the world, from its shape: every column it built, with the rock shell round it, from
     * three below the lowest floor to three above the highest ceiling (as CaveBuilder builds them).
     */
    public static Box oldCave(int ox, int oy, int oz, int minX, int minZ, int width, int depth, int lowestFloor, int highestTop, int shell) {
        return new Box(ox + minX - shell, oy + lowestFloor - 3, oz + minZ - shell,
            ox + minX + width - 1 + shell, oy + highestTop + 3, oz + minZ + depth - 1 + shell);
    }

    /**
     * Checks the union box before a rebuild. Returns null when it may be rebuilt, otherwise why not: it reaches past the
     * world's height limits, it's too big, or a block outside the old cave's bounds isn't empty. A block that can't be
     * read is a refusal too.
     *
     * @param worldMin the world's lowest block height
     * @param worldMax one above its highest block height, as Bukkit's getMaxHeight gives it
     */
    public static String check(Box union, Box old, int worldMin, int worldMax, Snapshot.Reader blocks) {
        if (union.y0() < worldMin || union.y1() >= worldMax) {
            return "The new cave doesn't fit in the world's height: it needs " + union.y0() + " to " + union.y1() + ", the world has " + worldMin + " to " + (worldMax - 1) + ".";
        }
        if (union.cells() > Snapshot.MAX_CELLS) return "The box covering both caves is " + union.cells() + " blocks, more than a backup can hold.";
        List<String> named = new ArrayList<>();
        long foreign = 0;
        for (int y = union.y0(); y <= union.y1(); y++) for (int z = union.z0(); z <= union.z1(); z++) for (int x = union.x0(); x <= union.x1(); x++) {
            if (old.contains(x, y, z)) continue;
            String b = blocks.get(x, y, z);
            if (b != null && EMPTY.contains(b)) continue;
            if (foreign++ < NAMED) named.add((b == null ? "unreadable" : b) + " at " + x + " " + y + " " + z);
        }
        if (foreign == 0) return null;
        return foreign + " blocks near the cave aren't the cave's, so nothing is cleared (" + String.join("; ", named)
            + (foreign > NAMED ? "; ..." : "") + "). Move them, or ask for a different place.";
    }
}
