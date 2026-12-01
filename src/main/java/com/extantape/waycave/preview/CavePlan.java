package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A cave as a plain grid of block data strings, before anything touches a world. Cell 0 is "nothing placed" (the
 * void around the cave's rock shell). Everything the checks, the renders and the builder need is kept here: where
 * players start, the gate, the labels, the zones kept clear, and the hidden passage.
 */
public final class CavePlan {
    public static final String VOID = "(void)";

    public final int w, h, d;
    public final long seed;
    public final String palette;
    private final short[] cells;
    private final List<String> ids = new ArrayList<>();
    private final Map<String, Short> index = new HashMap<>();

    /** Grid cells: feet of the spawn spot, and the way it faces (Minecraft yaw). */
    public int[] spawn;
    public float spawnYaw;
    /** The gate's centre on the floor (v = 0 is the first block above the floor). It faces south, +z. */
    public int[] gate;
    /** Labels: grid position (block centres) and MiniMessage text. */
    public final List<Label> labels = new ArrayList<>();
    /** Boxes no hanging decoration may enter: x0, y0, z0, x1, y1, z1, inclusive. */
    public final List<int[]> clearZones = new ArrayList<>();
    /** The hidden passage: the niche anyone may enter, the rockfall a player without access sees, and everything from
     *  this x on (rockfall included) is the protected side, whatever the y or z. -1 when the plan has no passage. */
    public final List<int[]> niche = new ArrayList<>(), rockfall = new ArrayList<>();
    public int protectedFromX = -1;
    /** Air cells where the server lets a glow swell and fade slowly. */
    public final List<int[]> breathe = new ArrayList<>();
    /**
     * Round 7: glow sprites, points in the air round elaborate trees and giant mushrooms where the plugin shows a small
     * drifting light (a particle, or a tiny glowing display entity). x, y, z in block units, then a phase 0 to 1.
     * They are not blocks: they give no light and block nothing. The color is the palette's sprite color.
     */
    public final List<double[]> sprites = new ArrayList<>();
    public int spriteRgb = 0xFFE7A0;
    /** Points a walk from the spawn must reach: name to feet cell. */
    public final Map<String, int[]> targets = new java.util.LinkedHashMap<>();
    /** Facts for the notes and renders. */
    public final Map<String, Object> facts = new java.util.LinkedHashMap<>();

    public record Label(double x, double y, double z, String text) {}

    public CavePlan(int w, int h, int d, long seed, String palette) {
        this.w = w; this.h = h; this.d = d; this.seed = seed; this.palette = palette;
        cells = new short[w * h * d];
        id(VOID);
    }

    public short id(String data) {
        Short s = index.get(data);
        if (s != null) return s;
        if (ids.size() >= Short.MAX_VALUE) throw new IllegalStateException("too many block kinds");
        short n = (short) ids.size();
        ids.add(data); index.put(data, n);
        return n;
    }

    public boolean in(int x, int y, int z) { return x >= 0 && y >= 0 && z >= 0 && x < w && y < h && z < d; }

    private int at(int x, int y, int z) { return (y * d + z) * w + x; }

    public String get(int x, int y, int z) { return in(x, y, z) ? ids.get(cells[at(x, y, z)]) : VOID; }

    public short raw(int x, int y, int z) { return in(x, y, z) ? cells[at(x, y, z)] : 0; }

    public void set(int x, int y, int z, String data) { if (in(x, y, z)) cells[at(x, y, z)] = id(data); }

    public boolean isVoid(int x, int y, int z) { return raw(x, y, z) == 0; }

    /** Void counts as solid rock for walking and light: it is never next to an open space a player can reach. */
    public String solidOrSelf(int x, int y, int z) {
        String s = get(x, y, z);
        return s.equals(VOID) ? "minecraft:stone" : s;
    }

    public List<String> kinds() { return List.copyOf(ids); }

    public boolean inNiche(int x, int y, int z) { return contains(niche, x, z); }

    public boolean inRockfall(int x, int y, int z) { return contains(rockfall, x, z); }

    private static boolean contains(List<int[]> cols, int x, int z) {
        for (int[] c : cols) if (c[0] == x && c[1] == z) return true;
        return false;
    }

    /** Blocks the rockfall is drawn from, for a player without access. Top row is roots. */
    public final List<String> rockfallMix = new ArrayList<>();
    /** What tops the rockfall heap: the palette's own floor growth. */
    public String rockfallCap = "minecraft:rooted_dirt";
    public int rockfallTop = -1;

    /**
     * The block a player without access is shown at a rockfall cell, the same for everyone: a heap of the wall's own rock,
     * mostly one kind with some of the next, the palette's floor block at the very top, and its front only two or three high so it
     * reads as rock that fell, not a wall. Null means that cell stays as it is.
     */
    public String rockfallAt(int x, int y, int z) {
        // The front of the heap is lower, two or three blocks, so it reads as rock that slid down against the wall behind.
        if (x == protectedFromX && y >= rockfallTop - 3 + Math.floorMod(z, 2)) return null;
        if (y >= rockfallTop) return rockfallCap;
        // The same rock as the crevice wall beside it at this height, so the crevice seems simply to end.
        for (int[] o : new int[][] {{0, -1}, {0, 1}, {0, -2}, {0, 2}, {1, 0}}) {
            String b = get(x + o[0], y, z + o[1]);
            if (!b.equals(VOID) && !Blocks.passable(b) && Blocks.top(b) == 1 && Blocks.glow(b) == 0) return b;
        }
        long h = Noise.mix(seed * 0x5DEECE66DL + x * 0x9E3779B1L + y * 0x85EBCA77L + z * 0xC2B2AE3DL);
        return rockfallMix.get(Math.floorMod(h, 10L) < 7 || rockfallMix.size() < 2 ? 0 : 1);
    }

    public boolean isProtected(int x, int y, int z) { return protectedFromX >= 0 && x >= protectedFromX; }
}
