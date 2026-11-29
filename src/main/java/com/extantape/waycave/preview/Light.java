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
    /** Walkway average every palette is brought up to, so all of them are equally bright underfoot. */
    public static final double MEAN = 11.0;

    public interface Spot { int[] at(int x, int y, int z); }

    final CavePlan p;
    final byte[] level;

    Light(CavePlan p) { this(p, true); }

    /** With hidden false, only the light you can see: the hidden light blocks are left out. */
    Light(CavePlan p, boolean hidden) {
        this.p = p;
        level = new byte[p.w * p.h * p.d];
        for (int y = 0; y < p.h; y++) for (int z = 0; z < p.d; z++) for (int x = 0; x < p.w; x++) {
            String b = p.get(x, y, z);
            if (!hidden && Blocks.name(b).equals("light")) continue;
            int g = Blocks.glow(b);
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

    public static Light visible(CavePlan p) { return new Light(p, false); }

    /** The block light a player's feet are in at a stand (on a slab, the block above it). */
    static int feet(CavePlan p, Light l, Checks.Stand s) {
        int fy = Blocks.passable(p.solidOrSelf(s.x(), s.fy(), s.z())) ? s.fy() : s.fy() + 1;
        return l.get(s.x(), fy, s.z());
    }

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
        // Then even out: light the darkest spots until the walkway average reaches MEAN, so every palette is as bright.
        int n = all.size();
        int[] fx = new int[n], fyy = new int[n], fz = new int[n], v = new int[n];
        long sum = 0;
        for (int k = 0; k < n; k++) {
            Checks.Stand s = all.get(k);
            fx[k] = s.x(); fz[k] = s.z();
            fyy[k] = Blocks.passable(p.solidOrSelf(s.x(), s.fy(), s.z())) ? s.fy() : s.fy() + 1;
            v[k] = l.get(fx[k], fyy[k], fz[k]);
            sum += v[k];
        }
        boolean[] noSpot = new boolean[n];
        for (int guard = 0; guard < 4000 && n > 0 && sum < MEAN * n; guard++) {
            int dark = -1;
            for (int k = 0; k < n; k++) if (!noSpot[k] && (dark < 0 || v[k] < v[dark])) dark = k;
            if (dark < 0 || v[dark] >= 15) break;
            Checks.Stand s = all.get(dark);
            int[] at = spot.at(s.x(), s.fy(), s.z());
            if (at == null) { noSpot[dark] = true; continue; }
            p.set(at[0], at[1], at[2], "minecraft:light[level=" + HIDDEN + ",waterlogged=false]");
            l.spread(at[0], at[1], at[2], HIDDEN);
            added++;
            for (int k = 0; k < n; k++) {
                if (Math.abs(fx[k] - at[0]) + Math.abs(fyy[k] - at[1]) + Math.abs(fz[k] - at[2]) > HIDDEN) continue;
                int nv = l.get(fx[k], fyy[k], fz[k]);
                sum += nv - v[k]; v[k] = nv;
            }
        }
        p.facts.put("hidden lights", added);
        return added;
    }
}
