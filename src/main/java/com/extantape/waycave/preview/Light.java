package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Block light over a plan, worked out the way the game spreads it (one level lost per block, stopped by anything
 * solid), counted cautiously. Fills every reachable floor spot to at least 9 with hidden light blocks.
 */
public final class Light {
    public static final int MIN = 9, HIDDEN = 13;

    public interface Spot { int[] at(int x, int y, int z); }

    final CavePlan p;
    final byte[] level;

    Light(CavePlan p) {
        this.p = p;
        level = new byte[p.w * p.h * p.d];
        for (int y = 0; y < p.h; y++) for (int z = 0; z < p.d; z++) for (int x = 0; x < p.w; x++) {
            int g = Blocks.glow(p.get(x, y, z));
            if (g > 0) spread(x, y, z, g);
        }
    }

    int i(int x, int y, int z) { return (y * p.d + z) * p.w + x; }

    public int get(int x, int y, int z) { return p.in(x, y, z) ? level[i(x, y, z)] : 0; }

    void spread(int sx, int sy, int sz, int lvl) {
        if (level[i(sx, sy, sz)] >= lvl) return;
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        level[i(sx, sy, sz)] = (byte) lvl;
        q.add(new int[] {sx, sy, sz});
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            int v = level[i(c[0], c[1], c[2])] - 1;
            if (v <= 0) continue;
            for (int[] d : dirs) {
                int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
                if (!p.in(x, y, z) || !Blocks.seeThrough(p.get(x, y, z)) || level[i(x, y, z)] >= v) continue;
                level[i(x, y, z)] = (byte) v;
                q.add(new int[] {x, y, z});
            }
        }
    }

    public static Light of(CavePlan p) { return new Light(p); }

    /** Adds hidden light until every spot a player can walk to from the start reaches MIN. Returns how many were added. */
    public static int fill(CavePlan p, int[] start, Spot spot) {
        Light l = new Light(p);
        Checks.Result r = Checks.reach(Checks.of(p), start, true, 1, p.h - 2); // everywhere a jump can reach, not only a walk
        List<Checks.Stand> all = new ArrayList<>(r.reached().values());
        all.sort(Comparator.comparingInt(Checks.Stand::x).thenComparingInt(Checks.Stand::z).thenComparingInt(Checks.Stand::fy));
        int added = 0;
        for (Checks.Stand s : all) {
            int fy = Blocks.passable(p.solidOrSelf(s.x(), s.fy(), s.z())) ? s.fy() : s.fy() + 1;
            if (l.get(s.x(), fy, s.z()) >= MIN) continue;
            int[] at = spot.at(s.x(), s.fy(), s.z());
            if (at == null) continue;
            p.set(at[0], at[1], at[2], "minecraft:light[level=" + HIDDEN + ",waterlogged=false]");
            l.spread(at[0], at[1], at[2], HIDDEN);
            added++;
        }
        p.facts.put("hidden lights", added);
        return added;
    }
}
