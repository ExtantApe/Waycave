package com.extantape.waycave.preview;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What a built cave shows: the share of each color family among the block faces you can see, how much of what you see
 * glows, how bright the walkways are, and how much of that light comes from light you can see. Used by the tests to hold
 * each palette to its color targets and to keep palettes equally lit and equally glowing.
 *
 * A face counts when it borders open space inside the cave. A plant counts as one face: from any one place you see about one face's worth of it.
 * The gate is left out: it belongs to the world it leads to, not to the palette.
 */
public final class Census {
    private Census() {}

    public record Report(Map<String, Double> shares, double glowPerMille, double walkMean, double visibleWalkMean,
                         int faces, Set<String> blocks) {
        public String summary() {
            StringBuilder sb = new StringBuilder();
            shares.forEach((k, v) -> sb.append(k).append(' ').append(Math.round(v * 100)).append("% "));
            return sb + String.format("glow %.0f per thousand, walkway light %.2f (%.2f from visible light)", glowPerMille, walkMean, visibleWalkMean);
        }
    }

    private static final Map<String, String> FAMILY = new LinkedHashMap<>();
    private static void fam(String family, String... names) { for (String n : names) FAMILY.put(n, family); }
    static {
        fam("grey", "stone", "andesite", "polished_andesite", "tuff", "polished_tuff", "deepslate", "cobbled_deepslate",
            "polished_deepslate", "cobblestone", "smooth_basalt", "basalt", "blackstone", "tuff_wall", "andesite_wall");
        fam("green", "moss_block", "moss_carpet", "mossy_cobblestone", "mossy_cobblestone_wall", "fern", "short_grass",
            "azalea", "cave_vines", "cave_vines_plant", "small_dripleaf", "verdant_froglight", "grass_block",
            "azalea_leaves", "firefly_bush");
        fam("pale", "calcite", "pale_moss_block", "pale_moss_carpet", "pale_hanging_moss", "sea_lantern", "prismarine",
            "glow_lichen", "sea_pickle", "diorite", "pale_oak_wood", "clay");
        fam("lavender", "pearlescent_froglight", "flowering_azalea", "flowering_azalea_leaves", "spore_blossom", "amethyst_block", "amethyst_cluster");
        fam("tan", "sandstone", "smooth_sandstone", "white_terracotta", "yellow_terracotta", "bone_block", "ochre_froglight",
            "glowstone", "mushroom_stem", "sandstone_wall", "sandstone_slab", "smooth_sandstone_slab");
        fam("rust", "orange_terracotta", "red_terracotta", "red_sandstone", "smooth_red_sandstone", "granite",
            "red_mushroom_block", "red_mushroom", "crimson_roots", "shroomlight", "weeping_vines", "weeping_vines_plant",
            "nether_wart_block", "leaf_litter", "crimson_hyphae", "stripped_crimson_hyphae", "open_eyeblossom", "red_sandstone_wall");
        fam("brown", "terracotta", "brown_terracotta", "packed_mud", "coarse_dirt", "dripstone_block", "pointed_dripstone",
            "hanging_roots", "rooted_dirt", "brown_mushroom_block", "brown_mushroom", "mud_bricks", "dirt");
        fam("accent", "green_terracotta", "cyan_terracotta", "dark_prismarine");
    }

    /** The color family of a block, or "other". */
    public static String family(String name) { return FAMILY.getOrDefault(name, "other"); }

    static boolean inGate(CavePlan p, int x, int y, int z) {
        int[] g = p.gate;
        return g != null && x >= g[0] + GateDesign.A0 - 1 && x <= g[0] + GateDesign.A1 + 1 && y >= g[1] - 1
            && y <= g[1] + GateDesign.V1 + 1 && z >= g[2] + GateDesign.D0 - 1 && z <= g[2] + GateDesign.D1 + 1;
    }

    /** Visible glow per thousand faces a palette's soft glows are trimmed to, so palettes glow alike. */
    public static final double GLOW_CAP = 40;

    /** Visible faces and the glow among them, without the light or reach work. */
    static double[] facesAndGlow(CavePlan p) {
        double faces = 0, glow = 0;
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int y = 0; y < p.h; y++) for (int z = 0; z < p.d; z++) for (int x = 0; x < p.w; x++) {
            if (p.isVoid(x, y, z) || inGate(p, x, y, z)) continue;
            String b = p.get(x, y, z), n = Blocks.name(b);
            if (n.equals("air") || n.equals("light") || n.equals("water")) continue;
            double seen = 0;
            if (Blocks.passable(b)) seen = 1;
            else for (int[] d : dirs) {
                String o = p.get(x + d[0], y + d[1], z + d[2]);
                if (!o.equals(CavePlan.VOID) && (Blocks.passable(o) || Blocks.water(o))) seen++;
            }
            faces += seen;
            glow += seen * Blocks.glow(b) / 15.0;
        }
        return new double[] {faces, glow};
    }

    public static Report of(CavePlan p) {
        Map<String, Double> count = new LinkedHashMap<>();
        double faces = 0, glow = 0;
        Set<String> blocks = new TreeSet<>();
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int y = 0; y < p.h; y++) for (int z = 0; z < p.d; z++) for (int x = 0; x < p.w; x++) {
            if (p.isVoid(x, y, z) || inGate(p, x, y, z)) continue;
            String b = p.get(x, y, z), n = Blocks.name(b);
            if (n.equals("air") || n.equals("light")) continue;
            if (!n.equals("water")) blocks.add(n);
            if (n.equals("water")) continue;
            double seen;
            if (Blocks.passable(b)) seen = 1;
            else {
                seen = 0;
                for (int[] d : dirs) {
                    String o = p.get(x + d[0], y + d[1], z + d[2]);
                    if (!o.equals(CavePlan.VOID) && (Blocks.passable(o) || Blocks.water(o))) seen++;
                }
            }
            if (seen == 0) continue;
            count.merge(family(n), seen, Double::sum);
            faces += seen;
            glow += seen * Blocks.glow(b) / 15.0;
        }
        Map<String, Double> shares = new LinkedHashMap<>();
        for (var e : count.entrySet()) shares.put(e.getKey(), e.getValue() / faces);
        Light all = Light.of(p), vis = Light.visible(p);
        Checks.Result r = Checks.reach(Checks.of(p), p.spawn, true, 1, p.h - 2); // the stands the light fill evens out
        double sum = 0, sumVis = 0;
        for (Checks.Stand s : r.reached().values()) { sum += Light.feet(p, all, s); sumVis += Light.feet(p, vis, s); }
        int n = Math.max(1, r.reached().size());
        return new Report(shares, 1000 * glow / faces, sum / n, sumVis / n, (int) faces, blocks);
    }
}
