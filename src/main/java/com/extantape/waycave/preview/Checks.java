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
    /**
     * Walking without jumping: a step up is at most 0.6 (a slab or a stair, a player's step height) and a step down at
     * most 1, with head room both ways. This is the walk every target in a cave must be reachable by.
     */
    public static Result gentle(Grid g, int[] start, int y0, int y1) {
        Map<Long, Stand> seen = new java.util.HashMap<>();
        java.util.ArrayDeque<Stand> q = new java.util.ArrayDeque<>();
        for (Stand s : stands(g, start[0], start[2], y0, y1)) if (s.fy() == start[1]) { seen.put(s.key(), s); q.add(s); }
        Map<Long, List<Stand>> cache = new java.util.HashMap<>();
        while (!q.isEmpty()) {
            Stand a = q.poll();
            for (int[] dd : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = a.x() + dd[0], nz = a.z() + dd[1];
                for (Stand b : cache.computeIfAbsent(key(nx, 0, nz), k -> stands(g, nx, nz, y0, y1))) {
                    double diff = b.sh() - a.sh();
                    if (diff > 0.6 + 1e-6 || diff < -1.0 - 1e-6) continue;
                    if (diff < 0 && !clear(g, nx, nz, Integer.MIN_VALUE, b.sh(), a.sh() + 1.79)) continue;
                    if (diff > 0 && !clear(g, a.x(), a.z(), Integer.MIN_VALUE, a.sh(), b.sh() + 1.79)) continue;
                    if (seen.putIfAbsent(b.key(), b) == null) q.add(b);
                }
            }
        }
        return new Result(seen, List.of());
    }

    /** The mean visible light (hidden light blocks left out) a walker's feet get, across every gently reached spot. */
    public static final double VISIBLE_WALK_MIN = 6.0;

    /**
     * Six open blocks over every spot the gentle walk reaches, outside the gate's own arch. A bottom slab at the feet is a
     * half step the walker stands on, so it counts as open there, leaving five and a half blocks over a step. Ledges a
     * player can only jump onto may be lower: a bumped head there is harmless, and the walkway stays tall.
     */
    public static List<String> headroom(CavePlan p, Grid g) {
        List<String> out = new java.util.ArrayList<>();
        int[] gate = p.gate;
        for (Stand st : gentle(g, p.spawn, 1, p.h - 2).reached().values()) {
            if (gate != null && Math.abs(st.x() - gate[0]) <= 3 && Math.abs(st.z() - gate[2]) <= 1) continue;
            for (int y = st.fy(); y < st.fy() + 6; y++) {
                String b = p.get(st.x(), y, st.z());
                if (Blocks.passable(b) || (y == st.fy() && b.contains("_slab[type=bottom"))) continue;
                out.add("low ceiling over " + st.x() + "," + st.z() + " (" + b + ")");
                break;
            }
        }
        return out;
    }

    /**
     * Everything a cave must pass before it is used, as a list of problems (empty means it passes): every target
     * reached by a gentle walk from the spawn, no drop anywhere a jumping player can get to, no hazard blocks, no
     * reachable spot under {@link Light#MIN} total light, and a mean visible walkway light of at least
     * {@link #VISIBLE_WALK_MIN}, with six open blocks over the walkway outside the gate's arch.
     */
    public static List<String> certify(CavePlan p) {
        List<String> out = new java.util.ArrayList<>();
        Grid g = of(p);
        Result walk = gentle(g, p.spawn, 1, p.h - 2);
        for (var e : p.targets.entrySet()) {
            int[] t = e.getValue();
            if (!walk.reaches(t[0], t[1], t[2])) out.add(e.getKey() + " needs a jump");
        }
        Result jump = reach(g, p.spawn, true, 1, p.h - 2);
        for (String d : jump.drops()) out.add(d);
        for (String h : hazards(g, 0, 0, 0, p.w - 1, p.h - 1, p.d - 1)) out.add("hazard " + h);
        out.addAll(headroom(p, g));
        Light all = Light.of(p), vis = Light.visible(p);
        for (String d : dark(g, jump, c -> all.get(c[0], c[1], c[2]), Light.MIN)) out.add("dark " + d);
        double sum = 0;
        for (Stand st : walk.reached().values()) sum += Light.feet(p, vis, st);
        double mean = walk.reached().isEmpty() ? 0 : sum / walk.reached().size();
        if (mean < VISIBLE_WALK_MIN) out.add(String.format(java.util.Locale.ROOT, "visible walkway light %.2f, under %.0f", mean, VISIBLE_WALK_MIN));
        return out;
    }
}
