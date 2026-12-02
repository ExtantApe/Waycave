package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A world's gate signature and the layered block gate built from it. Both ends of a gate pair are built from the same
 * signature by the same code, so the gate in the cave and the one in the world hold identical block data.
 *
 * Gate coordinates: a across (x), v up from the first block above the floor, d front (+z, the side players walk in
 * from). Three layers deep: an accent frame behind, the main arch with a keystone, and pilasters, a cornice, brackets
 * and hanging lanterns in front, on a two-slab threshold. The opening is a tinted glass display, so it can be walked.
 */
public final class GateDesign {
    public record Signature(String world, String shape, String main, String accent, String keystone, String detail, String glass) {
        public String describe() { return String.join(" ", shape, main, accent, keystone, detail, glass + "_glass"); }
    }
    public record Part(int a, int v, int d, String data) {}
    /** The glass in the opening: from (a0, v0) to (a1, v1) in the plane d = 0, as a thin block display. */
    public record Glass(double a0, double v0, double a1, double v1, double thick, String data) {}
    public record Blueprint(Signature signature, List<Part> parts, Glass glass) {
        public Map<String, String> byCell() {
            Map<String, String> m = new LinkedHashMap<>();
            for (Part p : parts) m.put(p.a + "," + p.v + "," + p.d, p.data);
            return m;
        }
    }

    /** Main stone families: full block, stairs, slab, wall. */
    static final String[][] FAMILIES = {
        {"mossy_stone_bricks", "mossy_stone_brick_stairs", "mossy_stone_brick_slab", "mossy_stone_brick_wall"},
        {"tuff_bricks", "tuff_brick_stairs", "tuff_brick_slab", "tuff_brick_wall"},
        {"deepslate_bricks", "deepslate_brick_stairs", "deepslate_brick_slab", "deepslate_brick_wall"},
        {"polished_blackstone_bricks", "polished_blackstone_brick_stairs", "polished_blackstone_brick_slab", "polished_blackstone_brick_wall"},
        {"stone_bricks", "stone_brick_stairs", "stone_brick_slab", "stone_brick_wall"},
        {"mud_bricks", "mud_brick_stairs", "mud_brick_slab", "mud_brick_wall"},
        {"end_stone_bricks", "end_stone_brick_stairs", "end_stone_brick_slab", "end_stone_brick_wall"},
    };
    /** Accent frame and keystone pairs. */
    static final String[][] ACCENTS = {
        {"polished_tuff", "chiseled_tuff_bricks"}, {"deepslate_tiles", "chiseled_deepslate"},
        {"polished_blackstone", "chiseled_polished_blackstone"}, {"calcite", "chiseled_stone_bricks"},
        {"smooth_basalt", "chiseled_tuff"}, {"dripstone_block", "chiseled_tuff_bricks"},
    };
    /**
     * Scratch (round 5): more main stones for the Waygrove gates. Kept out of FAMILIES so the dealt gates of every
     * existing palette stay as they were.
     */
    static final String[][] EXTRA_FAMILIES = {
        {"red_nether_bricks", "red_nether_brick_stairs", "red_nether_brick_slab", "red_nether_brick_wall"},
        {"resin_bricks", "resin_brick_stairs", "resin_brick_slab", "resin_brick_wall"},
        {"prismarine_bricks", "prismarine_brick_stairs", "prismarine_brick_slab", "prismarine_wall"},
        {"polished_diorite", "polished_diorite_stairs", "polished_diorite_slab", "diorite_wall"},
        {"cut_sandstone", "smooth_sandstone_stairs", "cut_sandstone_slab", "sandstone_wall"},
    };
    /** Scratch (round 5): when set, every preview gate uses this signature. */
    public static Signature OVERRIDE = null;
    static final String[] DETAILS = {"lantern", "soul_lantern"};
    /** Crown shapes, each with or without accent bands across the pillars, so gates differ in outline as well as stone. */
    static final String[] SHAPES = {"arch", "peak", "lintel", "arch-banded", "peak-banded", "lintel-banded"};
    static final String[] GLASS = {"lime", "light_blue", "cyan", "orange", "yellow", "pink", "white", "green", "red", "blue"};

    /**
     * One signature per world, dealt from the cave's seed in the order given, so no two worlds on a server share a main
     * stone and accent pair until every pair is used.
     */
    public static Map<String, Signature> deal(long seed, List<String> worlds) {
        Random r = new Random(Noise.mix(seed ^ 0x6A7EL));
        List<int[]> pairs = new ArrayList<>();
        for (int f = 0; f < FAMILIES.length; f++) for (int a = 0; a < ACCENTS.length; a++) pairs.add(new int[] {f, a});
        java.util.Collections.shuffle(pairs, r);
        // Spread main stones first: order the shuffled pairs so consecutive worlds take different families.
        // Ranks come from the shuffled order, fixed before sorting: reading the list while it sorts breaks the sort.
        java.util.IdentityHashMap<int[], Integer> ranks = new java.util.IdentityHashMap<>();
        for (int[] p : pairs) ranks.put(p, rank(pairs, p));
        pairs.sort(java.util.Comparator.comparingInt(ranks::get));
        Map<String, Signature> out = new LinkedHashMap<>();
        int i = 0;
        for (String world : worlds) {
            int[] p = pairs.get(i++ % pairs.size());
            out.put(world, new Signature(world, SHAPES[r.nextInt(SHAPES.length)], FAMILIES[p[0]][0], ACCENTS[p[1]][0], ACCENTS[p[1]][1],
                DETAILS[r.nextInt(DETAILS.length)], GLASS[r.nextInt(GLASS.length)]));
        }
        return out;
    }

    /** How many earlier pairs in the list share this pair's family: the first of each family sorts first. */
    private static int rank(List<int[]> pairs, int[] p) {
        int n = 0;
        for (int[] q : pairs) { if (q == p) break; if (q[0] == p[0]) n++; }
        return n;
    }

    static String[] family(String main) {
        for (String[] f : FAMILIES) if (f[0].equals(main)) return f;
        for (String[] f : EXTRA_FAMILIES) if (f[0].equals(main)) return f;
        throw new IllegalArgumentException("unknown main stone " + main);
    }

    /**
     * Scratch (round 6): six outlines drawn on the gate's grid, so gates differ in silhouette and not only in stone.
     * Rows run from v = 8 at the top to v = 0, columns from a = -3 to 3. Three layers: back (d = -1), main (d = 0) and
     * front (d = 1). M main block, A accent, K keystone, s bottom slab, t top slab, E and W bottom stairs rising toward
     * the east or west side, e and q the same stairs upside down, l a standing light, h a hanging light, c a chain.
     * The glass is sized to each outline's hole. None of them puts a block in the opening or in the walkway in front.
     */
    static final Map<String, String[][]> OUTLINES = new LinkedHashMap<>();
    static final Map<String, double[]> OUTLINE_GLASS = new LinkedHashMap<>();
    static {
        // A moon gate: a full ring of stone round a round window, lights on its shoulders.
        OUTLINES.put("moon", new String[][] {
            {"..AKA..", ".AA.AA.", "AA...AA", "A.....A", "A.....A", "A.....A", "A.....A", "AA...AA", ".A...A."},
            {".lMKMl.", ".MM.MM.", "MM...MM", "M.....M", "M.....M", "M.....M", "M.....M", "MM...MM", "EM...MW"},
            {".......", ".......", ".......", ".......", ".......", ".......", ".......", ".......", "E.....W"}});
        OUTLINE_GLASS.put("moon", new double[] {-2.5, 0.5, 2.5, 7.5});
        // A root arch: two uneven trunks, one foot flared, curling over into a knot; a light hangs from a forward root.
        OUTLINES.put("root", new String[][] {
            {".......", "..AA...", ".A.....", ".A...A.", ".A...A.", "AA...A.", "AA...A.", "AA...AA", "AA...AA"},
            {"..Ms...", ".MMKq..", ".Mq..M.", ".M...M.", ".M...M.", "WM...M.", "MM...Ml", "MM...MM", "MM...MM"},
            {".......", ".......", ".M.....", ".h.....", ".......", ".......", ".......", ".......", "E.....W"}});
        OUTLINE_GLASS.put("root", new double[] {-1.5, 0.5, 1.5, 6.0});
        // Twin pillars, broad at the foot and slender above, under a lintel that overhangs both, lights hung inside it.
        OUTLINES.put("twin", new String[][] {
            {"...l...", "qMMKMMe", ".KcccK.", ".A.h.A.", ".A...A.", ".A...A.", ".A...A.", ".A...A.", "AA...AA"},
            {".......", ".......", ".K...K.", ".M...M.", ".M...M.", ".M...M.", ".M...M.", ".M...M.", "EM...MW"},
            {".......", ".......", ".......", ".......", ".......", ".......", ".......", ".......", "......."}});
        OUTLINE_GLASS.put("twin", new double[] {-1.5, 0.5, 1.5, 6.0});
        // A lancet: tall slim sides drawing to a point, with low buttresses at both feet.
        OUTLINES.put("lancet", new String[][] {
            {"...K...", "..A.A..", ".A...A.", ".A...A.", ".A...A.", ".A...A.", "AA...AA", "AA...AA", "AA...AA"},
            {"...K...", "..EMW..", ".EM.MW.", ".M...M.", ".M...M.", "lM...Ml", "WM...ME", "MM...MM", "MM...MM"},
            {".......", ".......", ".......", ".......", ".......", ".......", ".......", ".......", "E.....W"}});
        OUTLINE_GLASS.put("lancet", new double[] {-1.5, 0.5, 1.5, 6.5});
        // A hexagon, a honeycomb cell standing on its point-sides, with lights on its upper corners.
        OUTLINES.put("hex", new String[][] {
            {".AAAAA.", "AA...AA", "A.....A", "A.....A", "A.....A", "A.....A", "A.....A", "AA...AA", ".A...A."},
            {".EMKMW.", "lM...Ml", "M.....M", "M.....M", "M.....M", "M.....M", "M.....M", "eM...Mq", ".M...M."},
            {".......", ".......", ".......", ".......", ".......", ".......", ".......", ".......", "E.....W"}});
        OUTLINE_GLASS.put("hex", new double[] {-2.5, 0.5, 2.5, 7.5});
        // A fan: plain pillars under a stepped half-wheel of stone, its rays in the accent between main stone.
        OUTLINES.put("fan", new String[][] {
            {".......", "..AAA..", ".AAAAA.", "AA...AA", ".A...A.", ".A...A.", ".A...A.", ".A...A.", "AA...AA"},
            {"..EKW..", ".EAKAW.", "EMAKAMW", ".Mq.eM.", ".M...M.", ".M...M.", ".M...M.", ".M...M.", "WM...ME"},
            {".......", ".......", ".......", ".......", ".h...h.", ".......", ".......", ".......", "E.....W"}});
        OUTLINE_GLASS.put("fan", new double[] {-1.5, 0.5, 1.5, 5.5});
    }

    static Blueprint buildOutline(Signature s) {
        String[] f = family(s.main);
        String[][] grid = OUTLINES.get(s.shape);
        List<Part> p = new ArrayList<>();
        for (int layer = 0; layer < 3; layer++) for (int row = 0; row < 9; row++) for (int col = 0; col < 7; col++) {
            int a = col - 3, v = 8 - row, d = layer - 1;
            char ch = grid[layer][row].charAt(col);
            String data = switch (ch) {
                case 'M' -> mc(f[0]);
                case 'A' -> mc(s.accent);
                case 'K' -> mc(s.keystone);
                case 's' -> mc(f[2]) + "[type=bottom,waterlogged=false]";
                case 't' -> mc(f[2]) + "[type=top,waterlogged=false]";
                case 'E' -> mc(f[1]) + "[facing=east,half=bottom,shape=straight,waterlogged=false]";
                case 'W' -> mc(f[1]) + "[facing=west,half=bottom,shape=straight,waterlogged=false]";
                case 'e' -> mc(f[1]) + "[facing=east,half=top,shape=straight,waterlogged=false]";
                case 'q' -> mc(f[1]) + "[facing=west,half=top,shape=straight,waterlogged=false]";
                case 'l' -> mc(s.detail) + "[hanging=false,waterlogged=false]";
                case 'h' -> mc(s.detail) + "[hanging=true,waterlogged=false]";
                case 'c' -> mc("iron_chain") + "[axis=y,waterlogged=false]";
                default -> null;
            };
            if (data == null) continue;
            if (inOpening(a, v, d) || (d == 1 && a >= -1 && a <= 1 && v <= 4)) throw new IllegalStateException("outline " + s.shape + " blocks the way at " + a + "," + v + "," + d);
            p.add(new Part(a, v, d, data));
        }
        for (int a = -1; a <= 1; a++) {
            p.add(new Part(a, 0, 0, mc(f[2]) + "[type=bottom,waterlogged=false]"));
            p.add(new Part(a, 0, 1, mc(f[2]) + "[type=bottom,waterlogged=false]"));
        }
        p.add(new Part(0, 2, 0, mc("light") + "[level=14,waterlogged=false]"));
        double[] gl = OUTLINE_GLASS.get(s.shape);
        return new Blueprint(s, List.copyOf(p), new Glass(gl[0], gl[1], gl[2], gl[3], 0.08, mc(s.glass + "_stained_glass")));
    }

    public static Blueprint build(Signature s) {
        if (OUTLINES.containsKey(s.shape)) return buildOutline(s);
        String[] f = family(s.main);
        String full = mc(f[0]), stairs = mc(f[1]), slab = mc(f[2]), wall = mc(f[3]);
        String acc = mc(s.accent), key = mc(s.keystone);
        List<Part> p = new ArrayList<>();
        // Back layer: an accent frame, one block wider than the arch.
        for (int side : new int[] {-1, 1}) {
            for (int v = 0; v <= 5; v++) p.add(new Part(3 * side, v, -1, acc));
            for (int v = 0; v <= 6; v++) p.add(new Part(2 * side, v, -1, acc));
        }
        for (int a = -1; a <= 1; a++) p.add(new Part(a, 7, -1, acc));
        p.add(new Part(-2, 7, -1, stairs + "[facing=east,half=bottom,shape=straight,waterlogged=false]"));
        p.add(new Part(2, 7, -1, stairs + "[facing=west,half=bottom,shape=straight,waterlogged=false]"));
        // Main layer: pillars, rounded corners, the keystone and a crown.
        for (int side : new int[] {-1, 1}) {
            for (int v = 0; v <= 5; v++) p.add(new Part(2 * side, v, 0, full));
            p.add(new Part(side, 5, 0, stairs + "[facing=" + (side < 0 ? "west" : "east") + ",half=top,shape=straight,waterlogged=false]"));
            p.add(new Part(3 * side, 0, 0, stairs + "[facing=" + (side < 0 ? "east" : "west") + ",half=bottom,shape=straight,waterlogged=false]"));
            p.add(new Part(2 * side, 6, 0, full));
            p.add(new Part(side, 6, 0, full));
        }
        p.add(new Part(0, 6, 0, key));
        p.add(new Part(0, 7, 0, key));
        String crown = s.shape.replace("-banded", "");
        if (crown.equals("peak")) {
            // A pointed crown: the shoulders rise to a keystone spire.
            p.add(new Part(-1, 7, 0, stairs + "[facing=east,half=bottom,shape=straight,waterlogged=false]"));
            p.add(new Part(1, 7, 0, stairs + "[facing=west,half=bottom,shape=straight,waterlogged=false]"));
            p.add(new Part(0, 8, 0, key));
        } else if (crown.equals("lintel")) {
            // A flat crown: a full lintel with the light standing on it.
            p.add(new Part(-1, 7, 0, full));
            p.add(new Part(1, 7, 0, full));
            p.add(new Part(0, 8, 0, mc(s.detail) + "[hanging=false,waterlogged=false]"));
        } else {
            p.add(new Part(-1, 7, 0, slab + "[type=bottom,waterlogged=false]"));
            p.add(new Part(1, 7, 0, slab + "[type=bottom,waterlogged=false]"));
            p.add(new Part(0, 8, 0, mc(s.detail) + "[hanging=false,waterlogged=false]"));
        }
        // Threshold: two slabs deep, so the step in is half a block.
        for (int a = -1; a <= 1; a++) {
            p.add(new Part(a, 0, 0, slab + "[type=bottom,waterlogged=false]"));
            p.add(new Part(a, 0, 1, slab + "[type=bottom,waterlogged=false]"));
        }
        // Front layer: stepped feet, wall pilasters, capitals, a cornice and lanterns on brackets.
        for (int side : new int[] {-1, 1}) {
            p.add(new Part(2 * side, 0, 1, stairs + "[facing=north,half=bottom,shape=straight,waterlogged=false]"));
            for (int v = 1; v <= 4; v++) p.add(new Part(2 * side, v, 1, wall + "[east=none,north=low,south=none,up=true,waterlogged=false,west=none]"));
            p.add(new Part(2 * side, 5, 1, full));
            p.add(new Part(3 * side, 5, 1, stairs + "[facing=" + (side < 0 ? "east" : "west") + ",half=top,shape=straight,waterlogged=false]"));
            p.add(new Part(3 * side, 4, 1, mc("iron_chain") + "[axis=y,waterlogged=false]"));
            p.add(new Part(3 * side, 3, 1, mc(s.detail) + "[hanging=true,waterlogged=false]"));
        }
        int reach = crown.equals("lintel") ? 3 : 2;
        for (int a = -reach; a <= reach; a++) p.add(new Part(a, 6, 1, slab + "[type=bottom,waterlogged=false]"));
        if (s.shape.endsWith("-banded")) {
            // Accent bands across the main pillars, low and high, as the world's mark.
            List<Part> banded = new ArrayList<>();
            for (Part q : p) banded.add(q.d() == 0 && Math.abs(q.a()) == 2 && (q.v() == 1 || q.v() == 4) ? new Part(q.a(), q.v(), q.d(), acc) : q);
            p = banded;
        }
        // A hidden light in the opening at head height, part of the design so both ends stay identical.
        p.add(new Part(0, 2, 0, mc("light") + "[level=14,waterlogged=false]"));
        return new Blueprint(s, List.copyOf(p), new Glass(-1.5, 0.5, 1.5, 5.0, 0.08, mc(s.glass + "_stained_glass")));
    }

    /** Opening cells a player walks into to travel: a in -1..1, v in 0..4, plus the arch's peak, at d = 0. */
    public static boolean inOpening(int a, int v, int d) {
        return d == 0 && ((a >= -1 && a <= 1 && v >= 0 && v <= 4) || (a == 0 && v == 5));
    }

    /** The box a gate takes, including the air inside it: a -3..3, v 0..8, d -1..1. */
    public static final int A0 = -3, A1 = 3, V0 = 0, V1 = 8, D0 = -1, D1 = 1;
    /** Label height over the floor, 0.6 above the crown's top. */
    public static final double LABEL_V = 9.6;

    static String mc(String n) { return "minecraft:" + n; }
}
