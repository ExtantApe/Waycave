package com.extantape.waycave.preview;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Walking and safety over any grid of block data strings: the plan itself, or a world read back block by block. A stand
 * is a place a player's feet can rest with room for their body. A walk moves to a side neighbour one step up or down at
 * most. The safety scan also lets players jump (1.25 blocks) and reports any spot where stepping sideways drops them two
 * blocks or more, and any water deeper than one block.
 */
public final class Checks {
    private Checks() {}

    public interface Grid { String get(int x, int y, int z); }

    public record Stand(int x, int z, double sh) {
        public int fy() { return (int) Math.floor(sh + 1e-6); }
        long key() { return Checks.key(x, fy(), z); }
    }

    static long key(int x, int y, int z) { return ((long) x & 0xFFFFF) | (((long) z & 0xFFFFF) << 20) | (((long) y & 0xFFF) << 40); }

    /** Every stand in one column, between y0 and y1. */
    public static List<Stand> stands(Grid g, int x, int z, int y0, int y1) {
        List<Stand> out = new ArrayList<>();
        for (int y = y0; y < y1; y++) {
            String b = g.get(x, y, z);
            if (Blocks.passable(b) || b.equals(CavePlan.VOID)) continue;
            double sh = y + Blocks.top(b);
            if (clear(g, x, z, y, sh, sh + 1.79) && !Blocks.water(g.get(x, (int) Math.floor(sh + 1), z))) out.add(new Stand(x, z, sh));
        }
        return out;
    }

    /** True when every block a body covers from h0 to h1 in this column lets a player through (skipping the support). */
    static boolean clear(Grid g, int x, int z, int support, double h0, double h1) {
        for (int y = (int) Math.floor(h0 + 1e-6); y <= (int) Math.floor(h1); y++) {
            if (y == support) continue;
            String b = g.get(x, y, z);
            // A slab a body stands on top of is under the body, not in it (v3 garden: paths have half steps).
            if (!Blocks.passable(b) && !(y == (int) Math.floor(h0 + 1e-6) && y + Blocks.top(b) <= h0 + 1e-6)) return false;
        }
        return true;
    }

    public record Result(Map<Long, Stand> reached, List<String> drops) {
        public boolean reaches(int x, int fy, int z) { return reached.containsKey(key(x, fy, z)); }
    }

    /**
     * Everywhere a player can get to from a start cell (feet). Walk mode climbs and drops one block at most; jump mode
     * climbs 1.25 and also records every drop of two or more beside a reachable stand.
     */
    public static Result reach(Grid g, int[] start, boolean jump, int y0, int y1) {
        Map<Long, Stand> seen = new HashMap<>();
        List<String> drops = new ArrayList<>();
        Map<Long, List<Stand>> cache = new HashMap<>();
        ArrayDeque<Stand> q = new ArrayDeque<>();
        for (Stand s : column(g, cache, start[0], start[2], y0, y1)) if (s.fy() == start[1]) { seen.put(s.key(), s); q.add(s); }
        double up = jump ? 1.25 : 1.0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            Stand a = q.poll();
            for (int[] dd : dirs) {
                int nx = a.x + dd[0], nz = a.z + dd[1];
                List<Stand> col = column(g, cache, nx, nz, y0, y1);
                for (Stand b : col) {
                    double diff = b.sh - a.sh;
                    if (diff > up + 1e-6 || diff < -1.0 - 1e-6) continue;
                    if (diff < 0 && !clear(g, nx, nz, Integer.MIN_VALUE, b.sh, a.sh + 1.79)) continue;
                    if (seen.putIfAbsent(b.key(), b) == null) q.add(b);
                }
                if (jump && clear(g, nx, nz, Integer.MIN_VALUE, a.sh, a.sh + 1.79)) {
                    Stand land = null;
                    for (Stand b : col) if (b.sh <= a.sh + 1e-6 && clear(g, nx, nz, Integer.MIN_VALUE, b.sh, a.sh + 1.79) && (land == null || b.sh > land.sh)) land = b;
                    double fall = land == null ? 99 : a.sh - land.sh;
                    if (fall >= 2 - 1e-6) drops.add(String.format("drop of %s from %d %.1f %d toward %d %d", fall >= 99 ? "nothing below" : String.format("%.1f", fall), a.x, a.sh, a.z, nx, nz));
                }
            }
        }
        return new Result(seen, drops);
    }

    private static List<Stand> column(Grid g, Map<Long, List<Stand>> cache, int x, int z, int y0, int y1) {
        return cache.computeIfAbsent(key(x, 0, z), k -> stands(g, x, z, y0, y1));
    }

    /** Water deeper than one block, lava, floor spikes and other traps in a box. */
    public static List<String> hazards(Grid g, int x0, int y0, int z0, int x1, int y1, int z1) {
        List<String> out = new ArrayList<>();
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            String b = g.get(x, y, z), n = Blocks.name(b);
            if (Blocks.water(b) && Blocks.water(g.get(x, y + 1, z))) out.add("water two deep at " + x + " " + y + " " + z);
            if (Blocks.water(b) && Blocks.water(g.get(x, y - 1, z))) out.add("water over water at " + x + " " + y + " " + z);
            if (n.equals("lava") || n.equals("magma_block") || n.equals("powder_snow") || n.equals("fire") || n.equals("soul_fire")
                || n.equals("cactus") || n.equals("sweet_berry_bush") || n.equals("big_dripleaf") || n.contains("spawner"))
                out.add(n + " at " + x + " " + y + " " + z);
            if (n.equals("pointed_dripstone") && b.contains("vertical_direction=up")) out.add("floor spike at " + x + " " + y + " " + z);
        }
        return out;
    }

    /** Hanging decoration inside any clear zone. */
    public static List<String> zoneProblems(Grid g, List<int[]> zones) {
        List<String> out = new ArrayList<>();
        for (int[] b : zones) for (int x = b[0]; x <= b[3]; x++) for (int y = b[1]; y <= b[4]; y++) for (int z = b[2]; z <= b[5]; z++)
            if (Blocks.hanging(g.get(x, y, z))) out.add(Blocks.name(g.get(x, y, z)) + " in a clear zone at " + x + " " + y + " " + z);
        return out;
    }

    /** Reachable stands whose feet block has block light under min. */
    public static List<String> dark(Grid g, Result r, java.util.function.ToIntFunction<int[]> light, int min) {
        List<String> out = new ArrayList<>();
        for (Stand s : r.reached.values()) {
            int y = Blocks.passable(g.get(s.x, s.fy(), s.z)) ? s.fy() : s.fy() + 1; // on a slab, the block above it
            int l = light.applyAsInt(new int[] {s.x, y, s.z});
            if (l < min) out.add("light " + l + " at " + s.x + " " + s.fy() + " " + s.z);
        }
        return out;
    }

    /** The plan with one change: a set of columns shown as solid rock, as a player without access sees the rockfall. */
    public static Grid withRockfall(CavePlan p) {
        return (x, y, z) -> {
            String r = p.inRockfall(x, y, z) && Blocks.passable(p.get(x, y, z)) ? p.rockfallAt(x, y, z) : null;
            return r != null ? r : p.solidOrSelf(x, y, z);
        };
    }

    public static Grid of(CavePlan p) { return p::solidOrSelf; }

    static IntPredicate none() { return i -> false; }
}
