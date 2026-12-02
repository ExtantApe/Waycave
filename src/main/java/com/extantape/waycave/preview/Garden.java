package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Scratch (concepts v4): the tended-garden floor. Off by default, so every existing palette renders as before.
 *
 * Four passes, each a rule the plugin could follow:
 *   1. Terrain: soft mounds and dips from one smooth noise. The pool goes in the lowest dip a path can reach.
 *   2. Paths: every route winds in a long S, three blocks wide, paved, with half slabs at every rise. The tunnel is paved
 *      too, up to the fallen rock, and on from the far side of it into chamber two, where a short path runs to the middle.
 *   3. Sections: two slow noise fields, warmth and earth, cut the floor into ember, fern and root sections. A cell's
 *      section is drawn by chance from the fields, so sections fade into each other over eight or ten blocks with no edge.
 *      Destinations and path bends pull warmth toward them.
 *   4. Planting: clumps, not beds. Clump centres sit on a jittered grid, each with its own size and its own species, and
 *      some are left out. The chance a cell is planted falls off from each clump's centre, so a clump thins into singles,
 *      and away from clumps a low background rate scatters single plants of the local section's mix. Height rises with
 *      distance from the path, with ragged layer boundaries. Gaps are moss, or leaf litter and rooted soil in root sections.
 */
public final class Garden {
    public static boolean ON = false;
    public static String PATH = "mud_bricks", SLAB = "mud_brick_slab", TUNNEL_SLAB = "tuff_slab";
    /** Share of a path's outer cells that moss creeps onto (0 keeps a crisp paved edge). */
    public static double SOFT = 0;
    /** Mound height in blocks (half the range from lowest dip to highest rise), and the noise scale. */
    public static double TERRAIN = 3, TERRAIN_SCALE = 18;
    /** Bend size as a share of route length. */
    public static double WIND = 0.2;
    /** Clump spacing in blocks, the share of clump sites left empty, the chance a cell between clumps is planted, and at a clump's heart. */
    public static double CLUMP = 6, EMPTY = 0.3, SCATTER = 0.16, PEAK = 0.62;
    /** Section fields: noise scale, and how much of the floor each warm or earthy section takes (0 to 1). */
    public static double SECTION_SCALE = 22, WARM = 0.45, EARTH = 0.35;
    /** Warmth gathered round destinations and path bends, and its reach in blocks beyond the pad. */
    public static double WARM_PULL = 0.25, ACCENT_R = 8;
    public static String LAWN_BLOCK = "moss_block";
    /** Lantern posts at destinations and bends (0 for none). */
    public static int POSTS = 1;
    /** Tall grove trees in garden mode (-1 keeps the default count), and the stems they pick from. */
    public static int TREES = -1;
    /** Scratch (round 6): grown trees in place of capped stems, lanterns hung in them, drift planting, a mixed path. */
    public static boolean GROWN_TREES = false, TREE_LANTERNS = false, DRIFTS = false;
    public static Map<String, Double> PATH_MIX = new java.util.LinkedHashMap<>();
    /** How much of a path's outer edge the lawn takes back, 0 to 1. */
    public static double EDGE_EAT = 0;
    public static List<String> STEMS = List.of();
    /** Crown mix by warmth: green crowns below LOW, red crowns above HIGH, turning crowns (red rim, green heart) between. */
    public static double CROWN_LOW = 0.42, CROWN_HIGH = 0.62;
    /** Scratch (round 5): blocks that used to be fixed. Defaults keep the round 4 look. */
    public static String EDGE = "moss_carpet", LITTER = "leaf_litter", GAP = "moss_carpet", RED_CROWN = "nether_wart_block", WARM_STRANDS = "weeping_vines";
    public static String POST = "mud_brick_wall";
    public static List<String> SOILS = List.of("rooted_dirt", "coarse_dirt"), LAMPS = List.of("lantern");
    /** Lawn mix by weight, drawn in soft patches by noise. Empty means the single LAWN_BLOCK. */
    public static Map<String, Double> LAWN = new java.util.LinkedHashMap<>();
    /** Lawn blocks that only appear where the warmth field is high (crimson nylium near the warm spots, for example). */
    public static String WARM_LAWN = null;
    /** Round 7: a third whole-crown tone for trees between the cool and warm fields (null: those trees keep the cool crown). */
    public static String TURN_CROWN = null;
    /** Round 7: light zones. 0 spreads light evenly; 1 gathers it into bright groves with calm, dimmer stretches between. */
    public static double GLOW_ZONES = 0;
    /** Round 7: lanterns standing on the ground beside paths, about every LAMP_GAP blocks (fewer in calm zones). Empty: none. */
    public static List<String> PATH_LAMPS = List.of();
    public static double LAMP_GAP = 9;
    /** Round 8: hidden light under the cave roof (level, 0 for none) about every CEILING_GAP blocks, skipped in calm stretches, so a dark roof never reads as a black void. */
    public static int CEILING_WASH = 0;
    public static double CEILING_GAP = 6;
    /** Round 7: small patches of other ground through the lawn (gravel, coarse dirt, moss and the like), and how much. */
    public static Map<String, Double> GROUND_PATCHES = new java.util.LinkedHashMap<>();
    public static double GROUND_PATCH_COVER = 0;
    /** Round 7: glow sprites (particles or display entities in game) round elaborate trees and giant mushrooms. */
    public static int SPRITE_RGB = 0xFFE7A0;
    public static double SPRITES = 0;
    /**
     * Round 8: path lanterns stand on a two-high fence post (LAMP_POST) instead of the ground; exposed nylium sides and
     * nylium under a block become NYLIUM_RISER; the wall behind the gate becomes GATE_BACKDROP; a five-deep apron of
     * GATE_APRON in front of the gate carries one concrete bar per world number; wall lights gather in grove clusters.
     * Crowns: a turning crown can be limited to mushrooms and to TURN_MAX trees, worn on TURN_STEM; a red crown can
     * have a RED_CORE inside, stand on RED_STEM, and be limited to RED_MAX trees. NEAR_PATH_BAN keeps lawn blocks
     * three or more from a paved cell.
     */
    public static String LAMP_POST = null, NYLIUM_RISER = null, GATE_BACKDROP = null, GATE_APRON = null;
    public static boolean NEST_CLUSTERS = false, TURN_TREES = true;
    public static String TURN_STEM = null, RED_CORE = null, RED_STEM = null;
    public static int TURN_MAX = 999, RED_MAX = 999;
    public static List<String> NEAR_PATH_BAN = List.of();
    /**
     * Giant mushroom caps. "dome" (round 8, the default): light in the cap's inner ring, seen only from below, and a
     * drooping rim with a few short strands. "classic": the caps Waywillow and Waymaple were designed and tested with,
     * with glowing gills under the rim (or light held in the rim where the look has strands), a lit stem top on small
     * mushrooms, longer strands from the rim and a red rim on a turning cap. Both keep strands out of zones and clear of
     * the head room over the nearest floor.
     */
    public static boolean CLASSIC_CAPS = false;

    // Species by section and layer. Low sits by the path, mid behind it, tall at the back.
    public static final Map<String, Double> FERN_LOW = new java.util.LinkedHashMap<>(Map.of("short_grass", 3.0, "fern", 2.0, "moss_carpet", 1.0));
    public static final Map<String, Double> FERN_MID = new java.util.LinkedHashMap<>(Map.of("fern", 4.0, "bush", 3.0, "firefly_bush", 1.0, "short_grass", 1.0));
    public static final Map<String, Double> FERN_TALL = new java.util.LinkedHashMap<>(Map.of("large_fern", 3.0, "tall_grass", 1.0, "fern", 1.0));
    public static final Map<String, Double> EMBER_LOW = new java.util.LinkedHashMap<>(Map.of("poppy", 1.5, "torchflower", 1.5, "short_grass", 2.0, "orange_tulip", 1.5));
    public static final Map<String, Double> EMBER_MID = new java.util.LinkedHashMap<>(Map.of("red_tulip", 1.5, "orange_tulip", 2.5, "torchflower", 2.0, "poppy", 1.0, "fern", 1.0));
    public static final Map<String, Double> EMBER_TALL = new java.util.LinkedHashMap<>(Map.of("rose_bush", 3.0, "large_fern", 1.0, "torchflower", 1.0));
    public static final Map<String, Double> ROOT_LOW = new java.util.LinkedHashMap<>(Map.of("leaf_litter", 3.0, "brown_mushroom", 1.0, "short_grass", 1.0));
    public static final Map<String, Double> ROOT_MID = new java.util.LinkedHashMap<>(Map.of("bush", 2.0, "fern", 2.0, "short_dry_grass", 1.0, "brown_mushroom", 1.0, "firefly_bush", 1.0));
    public static final Map<String, Double> ROOT_TALL = new java.util.LinkedHashMap<>(Map.of("large_fern", 2.0, "rose_bush", 1.0, "bush", 1.0));

    /** Blocks the garden itself writes on the ground. Each must be on the safe lists, and each exists in 26.1, 26.2 and 26.3. */
    public static final java.util.Set<String> SAFE_PATH = java.util.Set.of("mud_bricks", "packed_mud", "moss_block", "rooted_dirt",
        "mud_brick_slab", "tuff_slab", "stone_slab", "mossy_cobblestone_slab", "tuff_brick_slab", "coarse_dirt", "podzol",
        // Scratch (round 5). Full blocks and bottom slabs only; none is slippery, soft, hot or falling.
        "polished_diorite", "polished_diorite_slab", "bamboo_mosaic", "bamboo_mosaic_slab", "grass_block", "warped_nylium",
        "crimson_nylium", "soul_soil", "end_stone_bricks", "end_stone_brick_slab", "smooth_quartz", "smooth_quartz_slab",
        // Round 7 ground patches. Gravel falls and mud sinks, so both are left out.
        "mossy_cobblestone", "cobblestone", "tuff", "polished_tuff", "calcite", "pale_moss_block", "dirt", "dirt_path",
        "smooth_basalt", "blackstone", "end_stone", "diorite", "mycelium", "clay", "andesite", "deepslate",
        // Round 8: the shared sandstone path (smooth sandstone is the full block, so nothing falls), wart and plain sculk
        // ground. Sculk alone never spreads or shrieks; only catalysts and shriekers act, and neither is used.
        "smooth_sandstone", "sandstone", "smooth_sandstone_slab", "sandstone_slab", "warped_wart_block", "sculk");
    /** Ground a plant can root in (the dirt and nylium families). */
    static final java.util.Set<String> ROOTS_IN = java.util.Set.of("grass_block", "dirt", "coarse_dirt", "podzol", "rooted_dirt",
        "moss_block", "pale_moss_block", "mud", "mycelium", "warped_nylium", "crimson_nylium", "soul_soil");
    public static final java.util.Set<String> TWO_HIGH = java.util.Set.of("large_fern", "tall_grass", "rose_bush", "peony", "lilac", "pitcher_plant");
    /** Walls a lantern post may be made of. */
    static final java.util.Set<String> SAFE_POST = java.util.Set.of("mud_brick_wall", "polished_blackstone_wall", "resin_brick_wall",
        "end_stone_brick_wall", "red_nether_brick_wall", "polished_blackstone_brick_wall",
        // Round 8: fence posts. A fence is 1.5 high, so a lantern on a two-high post is out of reach of a jump.
        "warped_fence", "birch_fence", "cherry_fence", "spruce_fence", "mangrove_fence");
    private static final List<Map<String, Double>> SPECIES = new ArrayList<>();
    private static final List<Map<String, Double>> SPECIES_DEFAULT = new ArrayList<>();
    static {
        SPECIES.addAll(List.of(FERN_LOW, FERN_MID, FERN_TALL, EMBER_LOW, EMBER_MID, EMBER_TALL, ROOT_LOW, ROOT_MID, ROOT_TALL));
        for (var m : SPECIES) SPECIES_DEFAULT.add(new java.util.LinkedHashMap<>(m));
    }

    public static void reset() {
        ON = false; PATH = "mud_bricks"; SLAB = "mud_brick_slab"; TUNNEL_SLAB = "tuff_slab"; SOFT = 0; TERRAIN = 3; TERRAIN_SCALE = 18;
        WIND = 0.2; CLUMP = 6; EMPTY = 0.3; SCATTER = 0.16; PEAK = 0.62; SECTION_SCALE = 22; WARM = 0.45; EARTH = 0.35;
        WARM_PULL = 0.25; ACCENT_R = 8; LAWN_BLOCK = "moss_block"; POSTS = 1; TREES = -1; STEMS = List.of(); CROWN_LOW = 0.42; CROWN_HIGH = 0.62;
        EDGE = "moss_carpet"; LITTER = "leaf_litter"; GAP = "moss_carpet"; RED_CROWN = "nether_wart_block"; WARM_STRANDS = "weeping_vines";
        POST = "mud_brick_wall"; SOILS = List.of("rooted_dirt", "coarse_dirt"); LAMPS = List.of("lantern"); LAWN = new java.util.LinkedHashMap<>(); WARM_LAWN = null;
        GROWN_TREES = false; TREE_LANTERNS = false; DRIFTS = false; PATH_MIX = new java.util.LinkedHashMap<>(); EDGE_EAT = 0;
        TURN_CROWN = null; GLOW_ZONES = 0; PATH_LAMPS = List.of(); LAMP_GAP = 9; CEILING_WASH = 0; CEILING_GAP = 6; GROUND_PATCHES = new java.util.LinkedHashMap<>();
        GROUND_PATCH_COVER = 0; SPRITE_RGB = 0xFFE7A0; SPRITES = 0;
        LAMP_POST = null; NYLIUM_RISER = null; GATE_BACKDROP = null; GATE_APRON = null; NEST_CLUSTERS = false; TURN_TREES = true;
        TURN_STEM = null; RED_CORE = null; RED_STEM = null; TURN_MAX = 999; RED_MAX = 999; NEAR_PATH_BAN = List.of();
        CLASSIC_CAPS = false;
        for (int i = 0; i < SPECIES.size(); i++) { SPECIES.get(i).clear(); SPECIES.get(i).putAll(SPECIES_DEFAULT.get(i)); }
    }

    static List<String> list(Object o) { return ((List<?>) o).stream().map(String::valueOf).toList(); }

    static Map<String, Double> weights(Object o) {
        Map<String, Double> m = new java.util.LinkedHashMap<>();
        for (var e : ((Map<?, ?>) o).entrySet()) m.put(String.valueOf(e.getKey()), Double.parseDouble(String.valueOf(e.getValue())));
        return m;
    }

    public static void apply(Map<?, ?> m) {
        if (m == null) return;
        ON = true;
        for (var e : m.entrySet()) {
            String k = String.valueOf(e.getKey()), v = String.valueOf(e.getValue());
            switch (k) {
                case "path" -> PATH = v;
                case "slab" -> SLAB = v;
                case "tunnel-slab" -> TUNNEL_SLAB = v;
                case "soft" -> SOFT = Double.parseDouble(v);
                case "terrain" -> TERRAIN = Double.parseDouble(v);
                case "terrain-scale" -> TERRAIN_SCALE = Double.parseDouble(v);
                case "wind" -> WIND = Double.parseDouble(v);
                case "clump" -> CLUMP = Double.parseDouble(v);
                case "empty" -> EMPTY = Double.parseDouble(v);
                case "scatter" -> SCATTER = Double.parseDouble(v);
                case "peak" -> PEAK = Double.parseDouble(v);
                case "section-scale" -> SECTION_SCALE = Double.parseDouble(v);
                case "warm" -> WARM = Double.parseDouble(v);
                case "earth" -> EARTH = Double.parseDouble(v);
                case "warm-pull" -> WARM_PULL = Double.parseDouble(v);
                case "accent-radius" -> ACCENT_R = Double.parseDouble(v);
                case "lawn-block" -> LAWN_BLOCK = v;
                case "posts" -> POSTS = Integer.parseInt(v);
                case "trees" -> TREES = Integer.parseInt(v);
                case "stems" -> STEMS = ((List<?>) e.getValue()).stream().map(String::valueOf).toList();
                case "crown-low" -> CROWN_LOW = Double.parseDouble(v);
                case "crown-high" -> CROWN_HIGH = Double.parseDouble(v);
                case "edge" -> EDGE = v;
                case "litter" -> LITTER = v;
                case "gap" -> GAP = v;
                case "red-crown" -> RED_CROWN = v;
                case "warm-strands" -> WARM_STRANDS = v;
                case "post" -> POST = v;
                case "soils" -> SOILS = list(e.getValue());
                case "lamps" -> LAMPS = list(e.getValue());
                case "lawn" -> LAWN = weights(e.getValue());
                case "warm-lawn" -> WARM_LAWN = v;
                case "grown-trees" -> GROWN_TREES = Boolean.parseBoolean(v);
                case "tree-lanterns" -> TREE_LANTERNS = Boolean.parseBoolean(v);
                case "drifts" -> DRIFTS = Boolean.parseBoolean(v);
                case "path-mix" -> PATH_MIX = weights(e.getValue());
                case "edge-eat" -> EDGE_EAT = Double.parseDouble(v);
                case "turn-crown" -> TURN_CROWN = v;
                case "glow-zones" -> GLOW_ZONES = Double.parseDouble(v);
                case "path-lamps" -> PATH_LAMPS = list(e.getValue());
                case "lamp-gap" -> LAMP_GAP = Double.parseDouble(v);
                case "ceiling-wash" -> CEILING_WASH = Math.max(0, Math.min(12, Integer.parseInt(v)));
                case "ceiling-gap" -> CEILING_GAP = Math.max(4, Double.parseDouble(v));
                case "ground-patches" -> GROUND_PATCHES = weights(e.getValue());
                case "ground-patch-cover" -> GROUND_PATCH_COVER = Double.parseDouble(v);
                case "sprite-color" -> SPRITE_RGB = Integer.parseInt(v.replace("#", ""), 16);
                case "sprites" -> SPRITES = Double.parseDouble(v);
                case "lamp-post" -> LAMP_POST = v;
                case "nylium-riser" -> NYLIUM_RISER = v;
                case "gate-backdrop" -> GATE_BACKDROP = v;
                case "gate-apron" -> GATE_APRON = v;
                case "nest-clusters" -> NEST_CLUSTERS = Boolean.parseBoolean(v);
                case "turn-trees" -> TURN_TREES = Boolean.parseBoolean(v);
                case "turn-stem" -> TURN_STEM = v;
                case "turn-max" -> TURN_MAX = Integer.parseInt(v);
                case "red-core" -> RED_CORE = v;
                case "red-stem" -> RED_STEM = v;
                case "red-max" -> RED_MAX = Integer.parseInt(v);
                case "near-path-ban" -> NEAR_PATH_BAN = list(e.getValue());
                case "mushroom-caps" -> CLASSIC_CAPS = switch (v) {
                    case "classic" -> true;
                    case "dome" -> false;
                    default -> throw new IllegalArgumentException("mushroom-caps must be classic or dome, not " + v);
                };
                case "species" -> {
                    // species: {fern: [low, mid, tall], ember: [...], root: [...]}, each a weight map.
                    String[] secs = {"fern", "ember", "root"};
                    Map<?, ?> sp = (Map<?, ?>) e.getValue();
                    for (int i = 0; i < 3; i++) {
                        Object layers = sp.get(secs[i]);
                        if (layers == null) continue;
                        List<?> ls = (List<?>) layers;
                        for (int l = 0; l < 3; l++) { SPECIES.get(i * 3 + l).clear(); SPECIES.get(i * 3 + l).putAll(weights(ls.get(l))); }
                    }
                }
                default -> throw new IllegalArgumentException("garden key " + k);
            }
        }
        List<String> ground = new ArrayList<>(List.of(PATH, SLAB, TUNNEL_SLAB, LAWN_BLOCK));
        ground.addAll(SOILS); ground.addAll(LAWN.keySet()); ground.addAll(PATH_MIX.keySet()); ground.addAll(GROUND_PATCHES.keySet()); if (WARM_LAWN != null) ground.add(WARM_LAWN);
        for (String b : ground)
            if (!SAFE_PATH.contains(b)) throw new IllegalArgumentException("garden block not on the safe list: " + b);
        if (LAMP_POST != null && !SAFE_POST.contains(LAMP_POST)) throw new IllegalArgumentException("lamp post not on the safe list: " + LAMP_POST);
        for (String b : java.util.Arrays.asList(NYLIUM_RISER, GATE_BACKDROP, GATE_APRON, RED_CORE, RED_STEM, TURN_STEM))
            if (b != null && !Palette.SAFE_SOLID.contains(b)) throw new IllegalArgumentException("garden block not on the safe solid list: " + b);
        if (!SAFE_POST.contains(POST)) throw new IllegalArgumentException("post not on the safe list: " + POST);
        for (String l : LAMPS) if (!l.equals("lantern") && !l.equals("soul_lantern")) throw new IllegalArgumentException("lamp " + l);
        for (String l : PATH_LAMPS) if (!l.equals("lantern") && !l.equals("soul_lantern")) throw new IllegalArgumentException("path lamp " + l);
        for (var sp : SPECIES) for (String b : sp.keySet())
            if (!Blocks.passable("minecraft:" + b) && !b.equals("leaf_litter") && !TWO_HIGH.contains(b))
                throw new IllegalArgumentException("garden plant not passable: " + b);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // State the generator fills in while it shapes routes.

    /** Distance from each column to its route's centre line (99 where no route). Paved where it is 1.6 or less. */
    final double[][] routeD;
    final boolean[][] paved;
    /** Warm spots: x, z, unused, and the radius of the pad they sit in. Destinations and each path's main bend. */
    final List<double[]> accents = new ArrayList<>();
    final CaveGen g;
    double[][] edgeD;
    int slabs, maxStepTenths, posts, tunnelPaved;
    final int[] sectionCells = new int[3];

    Garden(CaveGen g) {
        this.g = g;
        routeD = new double[CaveGen.W][CaveGen.D];
        for (double[] row : routeD) java.util.Arrays.fill(row, 99);
        paved = new boolean[CaveGen.W][CaveGen.D];
    }

    static double ground(CaveGen g, int x, int z) {
        return 3 + TERRAIN * g.n1.fbm(x / TERRAIN_SCALE, z / TERRAIN_SCALE, 2);
    }

    void accent(double x, double z, double r) { accents.add(new double[] {x, z, accents.size() % 2, r}); }

    // ---------------------------------------------------------------------------------------------------------------
    // Sections

    /** Warmth at a column, 0 to 1: a slow field, raised near destinations and bends. */
    double warmth(double x, double z) {
        double w = 0.5 + 0.75 * g.n2.fbm(x / SECTION_SCALE + 31, z / SECTION_SCALE + 17, 2);
        double pull = 0;
        for (double[] a : accents) {
            double d = Math.hypot(x - a[0], z - a[1]) / (a[3] + ACCENT_R);
            pull = Math.max(pull, Math.exp(-d * d));
        }
        return CaveGen.clamp(w + WARM_PULL * pull, 0, 1);
    }

    /**
     * Round 7 light zones, 0 to 1: a slow field that gathers light into bright groves (high) and leaves calm stretches
     * between (low). Nests, path lanterns and glow sprites all follow it, so a bright part reads as one place. Light
     * still never falls under the floor: the hidden fill tops every reachable stand up to Light.MIN wherever this is low.
     */
    double glow(double x, double z) {
        if (GLOW_ZONES <= 0) return 0.5;
        double v = 0.5 + 0.9 * g.n3.fbm(x / 26.0 + 7, z / 26.0 - 3, 2);
        return CaveGen.clamp(0.5 + (v - 0.5) * GLOW_ZONES * 1.6, 0, 1);
    }

    double earthiness(double x, double z) { return CaveGen.clamp(0.5 + 0.75 * g.n4.fbm(x / SECTION_SCALE + 53, z / SECTION_SCALE - 7, 2), 0, 1); }

    /** 0 fern, 1 ember, 2 root. Drawn by chance from the two fields, so neighbouring sections share a wide mixed border. */
    int section(double x, double z, double h) {
        double ember = CaveGen.smooth(CaveGen.clamp((warmth(x, z) - (1 - WARM)) / 0.28 + 0.5, 0, 1));
        if (h < ember) return 1;
        double root = CaveGen.smooth(CaveGen.clamp((earthiness(x, z) - (1 - EARTH)) / 0.28 + 0.5, 0, 1));
        return (h - ember) / Math.max(1e-6, 1 - ember) < root ? 2 : 0;
    }

    static Map<String, Double> mix(int section, int layer) {
        return switch (section * 3 + layer) {
            case 3 -> EMBER_LOW; case 4 -> EMBER_MID; case 5 -> EMBER_TALL;
            case 6 -> ROOT_LOW; case 7 -> ROOT_MID; case 8 -> ROOT_TALL;
            case 0 -> FERN_LOW; case 1 -> FERN_MID; default -> FERN_TALL;
        };
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Paving: after rock and floors are filled, before growth.

    void pave() {
        CavePlan plan = g.plan;
        String path = CaveGen.mc(PATH), lawn = CaveGen.mc(LAWN_BLOCK);
        paveTunnelAndChamber();
        for (int x = 1; x < CaveGen.W - 1; x++) for (int z = 1; z < CaveGen.D - 1; z++) {
            if (g.kind[x][z] == 0) continue;
            boolean cavern = g.kind[x][z] == 1 || g.kind[x][z] == 2;
            if (!cavern && !paved[x][z]) continue;
            int f = g.floor[x][z];
            if (!plan.get(x, f + 1, z).equals(Blocks.AIR) || Blocks.water(plan.get(x, f, z)) || !g.isRock(x, f, z)) { paved[x][z] = false; continue; }
            String top = plan.get(x, f, z);
            if (top.contains("froglight") || top.contains("lantern")) { paved[x][z] = false; continue; }
            if (paved[x][z] && EDGE_EAT > 0 && routeD[x][z] >= 1.0 && g.kind[x][z] != 3 && g.kind[x][z] != 4
                && 0.5 + 0.5 * g.n4.get(x / 2.5 + 61, z / 2.5 - 13) < EDGE_EAT * (routeD[x][z] - 0.6)) {
                // Scratch (round 6): the lawn takes back the path's outer edge in soft bites, so the border isn't ruled.
                plan.set(x, f, z, lawnAt(x, z, lawn));
            }
            else if (paved[x][z] && !PATH_MIX.isEmpty())
                plan.set(x, f, z, CaveGen.mc(Palette.pick(PATH_MIX, CaveGen.clamp(0.5 + 0.7 * g.n2.fbm(x / 4.0 + 90, z / 4.0 + 90, 2), 0, 0.999))));
            else if (paved[x][z]) plan.set(x, f, z, path);
            else if (g.paletteRockOrFloor(top)) plan.set(x, f, z, lawnAt(x, z, lawn));
        }
        // Half steps: the lower of two paved neighbours a block apart takes a bottom slab.
        String slab = CaveGen.mc(SLAB) + "[type=bottom,waterlogged=false]", tslab = CaveGen.mc(TUNNEL_SLAB) + "[type=bottom,waterlogged=false]";
        boolean[][] put = new boolean[CaveGen.W][CaveGen.D];
        for (int x = 1; x < CaveGen.W - 1; x++) for (int z = 1; z < CaveGen.D - 1; z++) {
            boolean route = paved[x][z], tunnel = g.kind[x][z] == 3 || g.kind[x][z] == 4;
            if (!route && !tunnel) continue;
            if (plan.inRockfall(x, g.floor[x][z] + 1, z) || plan.inNiche(x, g.floor[x][z] + 1, z)) continue;
            int f = g.floor[x][z];
            if (!plan.get(x, f + 1, z).equals(Blocks.AIR) || g.inGateBox(x, f + 1, z)) continue;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = x + d[0], nz = z + d[1];
                boolean same = route ? paved[nx][nz] : (g.kind[nx][nz] == 3 || g.kind[nx][nz] == 4);
                if (same && g.floor[nx][nz] == f + 1) { put[x][z] = true; break; }
            }
        }
        for (int x = 1; x < CaveGen.W - 1; x++) for (int z = 1; z < CaveGen.D - 1; z++) if (put[x][z]) {
            plan.set(x, g.floor[x][z] + 1, z, paved[x][z] ? slab : tslab);
            slabs++;
        }
        if (SOFT > 0) for (int x = 1; x < CaveGen.W - 1; x++) for (int z = 1; z < CaveGen.D - 1; z++) {
            if (!paved[x][z] || put[x][z] || routeD[x][z] < 1.0) continue;
            double v = 0.5 + 0.5 * g.n3.get(x / 3.0 + 40, z / 3.0);
            if (v < SOFT * 1.4 && plan.get(x, g.floor[x][z] + 1, z).equals(Blocks.AIR)) plan.set(x, g.floor[x][z] + 1, z, dressFlat(GAP));
        }
        double worst = 0;
        for (int x = 1; x < CaveGen.W - 1; x++) for (int z = 1; z < CaveGen.D - 1; z++) {
            if (!paved[x][z]) continue;
            for (int[] d : new int[][] {{1, 0}, {0, 1}}) {
                int nx = x + d[0], nz = z + d[1];
                if (paved[nx][nz]) worst = Math.max(worst, Math.abs(stand(x, z) - stand(nx, nz)));
            }
        }
        maxStepTenths = (int) Math.round(worst * 10);
        plan.facts.put("path max step", worst);
        plan.facts.put("path slabs", slabs);
        plan.facts.put("tunnel and chamber-two cells paved", tunnelPaved);
        edgeD = new double[CaveGen.W][CaveGen.D];
        for (int x = 0; x < CaveGen.W; x++) for (int z = 0; z < CaveGen.D; z++) {
            double best = 99;
            for (int dx = -9; dx <= 9; dx++) for (int dz = -9; dz <= 9; dz++) {
                int nx = x + dx, nz = z + dz;
                if (nx >= 0 && nz >= 0 && nx < CaveGen.W && nz < CaveGen.D && paved[nx][nz]) best = Math.min(best, Math.hypot(dx, dz));
            }
            edgeD[x][z] = best;
        }
    }

    /**
     * The tunnel is paved wall to wall, except the fallen rock, so the path runs up to the rockfall and on from its far side.
     * In chamber two a path three wide runs from the tunnel's end to the middle, ending in a small round plaza.
     */
    void paveTunnelAndChamber() {
        CavePlan plan = g.plan;
        int[] t = plan.targets.get("chamber two");
        int ex = -1, ez = -1;
        double bestE = 1e9;
        for (int x = 1; x < CaveGen.W - 1; x++) for (int z = 1; z < CaveGen.D - 1; z++) {
            if (g.kind[x][z] == 3) {
                if (plan.inRockfall(x, g.floor[x][z] + 1, z)) continue;
                paved[x][z] = true; routeD[x][z] = 0.5; tunnelPaved++;
                // The tunnel cell nearest chamber two's middle that touches the chamber is where its path starts.
                if (t != null) for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (g.kind[x + d[0]][z + d[1]] == 4) {
                    double dd = Math.hypot(x - t[0], z - t[2]);
                    if (dd < bestE) { bestE = dd; ex = x; ez = z; }
                }
            }
        }
        if (t == null || ex < 0) return;
        double len = Math.hypot(t[0] - ex, t[2] - ez), nx = -(t[2] - ez) / len, nz = (t[0] - ex) / len;
        double bend = (g.hash(ex, 0, ez, 80) < 0.5 ? -1 : 1) * 0.15 * len;
        for (int x = 1; x < CaveGen.W - 1; x++) for (int z = 1; z < CaveGen.D - 1; z++) {
            if (g.kind[x][z] != 4) continue;
            double best = Math.hypot(x - t[0], z - t[2]) - 1.2; // the plaza
            for (int i = 0; i <= 40; i++) {
                double s = i / 40.0, off = Math.sin(Math.PI * s) * bend;
                double px = ex + (t[0] - ex) * s + nx * off, pz = ez + (t[2] - ez) * s + nz * off;
                best = Math.min(best, Math.hypot(x - px, z - pz));
            }
            if (best <= 1.6) { paved[x][z] = true; routeD[x][z] = Math.max(0, best); tunnelPaved++; }
        }
    }

    /** Lawn block for a column: soft noise patches drawn from the lawn mix, with the warm lawn near warm spots. */
    String lawnAt(int x, int z, String fallback) {
        String b = lawnPick(x, z, fallback);
        // Round 8: some ground (podzol's dark top) stays three blocks back from a path, so the path's edge keeps its contrast.
        if (!NEAR_PATH_BAN.isEmpty() && NEAR_PATH_BAN.contains(Blocks.name(b))) {
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                int nx = x + dx, nz = z + dz;
                if (nx >= 0 && nz >= 0 && nx < CaveGen.W && nz < CaveGen.D && paved[nx][nz] && dx * dx + dz * dz <= 9) return fallback;
            }
        }
        return b;
    }

    String lawnPick(int x, int z, String fallback) {
        // Round 7: small soft patches of other ground, so a lawn reads as ground and not as one carpet.
        if (!GROUND_PATCHES.isEmpty() && 0.5 + 0.5 * g.n3.get(x / 3.2 + 211, z / 3.2 - 97) + (g.hash(x, 1, z, 78) - 0.5) * 0.15 > 1 - GROUND_PATCH_COVER)
            return CaveGen.mc(Palette.pick(GROUND_PATCHES, CaveGen.clamp(0.5 + 0.7 * g.n1.fbm(x / 9.0 - 33, z / 9.0 + 71, 2), 0, 0.999)));
        if (WARM_LAWN != null && warmth(x, z) > 0.62 + 0.1 * g.n3.get(x / 3.0 + 11, z / 3.0)) return CaveGen.mc(WARM_LAWN);
        if (LAWN.isEmpty()) return fallback;
        double v = CaveGen.clamp(0.5 + 0.6 * g.n4.fbm(x / 7.0 + 120, z / 7.0 - 40, 2) + (g.hash(x, 0, z, 77) - 0.5) * 0.12, 0, 0.999);
        return CaveGen.mc(Palette.pick(LAWN, v));
    }

    boolean isLawn(String b) {
        if (b.equals(CaveGen.mc(LAWN_BLOCK)) || (WARM_LAWN != null && b.equals(CaveGen.mc(WARM_LAWN)))) return true;
        for (String l : LAWN.keySet()) if (b.equals(CaveGen.mc(l))) return true;
        return false;
    }

    double stand(int x, int z) {
        int f = g.floor[x][z];
        String above = g.plan.get(x, f + 1, z);
        if (Blocks.name(above).endsWith("_slab")) return f + 1.5;
        return f + 1;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Planting: called by CaveDress for each reachable floor cell. Returns true when it handled the cell.

    boolean plant(CaveDress dress, int x, int y, int z) {
        CavePlan plan = g.plan;
        if (paved[x][z] || Blocks.name(plan.get(x, y - 1, z)).endsWith("_slab")) return true; // paths stay clear
        // Round 7: stone and other patches a plant cannot root in stay bare, as they would in game.
        String under = Blocks.name(plan.get(x, y - 1, z));
        if (GROUND_PATCHES.containsKey(under) && !ROOTS_IN.contains(under)) return true;
        double d = edgeD[x][z];
        double hf = g.hash(x, y, z, 71), hs = g.hash(x, y, z, 72), hsec = g.hash(x, y, z, 74);
        int sec = section(x, z, hsec);
        sectionCells[sec]++;
        // Root sections: the ground itself turns to rooted soil and coarse dirt in soft patches.
        if (sec == 2 && !SOILS.isEmpty() && g.n3.get(x / 4.0 + 70, z / 4.0) > 0.05 && isLawn(plan.get(x, y - 1, z)))
            plan.set(x, y - 1, z, CaveGen.mc(SOILS.get(Math.min(SOILS.size() - 1, (int) (g.hash(x, y, z, 75) * SOILS.size())))));
        // Water's edge: dripleaf on about half the ring, in runs.
        String edge = g.pal.poolEdge();
        if (edge != null && dress.poolSide(x, y, z) && dress.air(x, y + 1, z) && g.n4.get(x / 2.5 + 9, z / 2.5) > -0.1) {
            String facing = new String[] {"north", "south", "east", "west"}[(int) (g.hash(x, y, z, 73) * 4)];
            plan.set(x, y, z, "minecraft:" + edge + "[facing=" + facing + ",half=lower,waterlogged=false]");
            plan.set(x, y + 1, z, "minecraft:" + edge + "[facing=" + facing + ",half=upper,waterlogged=false]");
            return true;
        }
        // Path edge: moss mostly, broken by low plants and bare spots, so the border isn't a ruled line.
        if (d <= 1.01) {
            if (hf < 0.5) plan.set(x, y, z, dress.plant(EDGE, x, y, z));
            else if (hf < 0.68) { String lp = Palette.pick(mix(sec, 0), hs); if (!TWO_HIGH.contains(lp)) plan.set(x, y, z, dress.plant(lp, x, y, z)); }
            else if (sec == 2 && hf < 0.8) plan.set(x, y, z, dress.plant(LITTER, x, y, z));
            return true;
        }
        // Pads round the destinations: mostly open, with a few singles round their rim.
        if (g.kind[x][z] == 2 && hf > 0.12) return true;
        // Layers: low, mid, tall by distance from the path, with ragged boundaries.
        double dl = d + (g.hash(x, y, z, 76) - 0.5) * 1.6;
        int layer = dl < 2.4 ? 0 : dl < 4.2 ? 1 : 2;
        if (layer == 2 && d < 3.2) layer = 1;
        // Clumps: the strongest nearby clump sets the chance and, near its heart, the species.
        double best = 0; int cs = -1; double ch = 0;
        if (DRIFTS) {
            // Scratch (round 6): drifts. Each is one species in a long ragged oval, laid along a slow flow field so
            // neighbouring drifts run the same way, the way plants spread along a slope or a seep.
            double cell = CLUMP * 1.4;
            int dgx = (int) Math.floor(x / cell), dgz = (int) Math.floor(z / cell);
            for (int i = dgx - 2; i <= dgx + 2; i++) for (int j = dgz - 2; j <= dgz + 2; j++) {
                if (g.hash(i, 1, j, 62) < EMPTY) continue;
                double cx = (i + g.hash(i, 0, j, 60)) * cell, cz = (j + g.hash(i, 0, j, 61)) * cell;
                double ang = Math.PI * g.n3.get(cx / 40.0 + 5, cz / 40.0 - 5);
                double along = 1.8 + 3.4 * g.hash(i, 2, j, 63), across = 0.9 + 1.2 * g.hash(i, 5, j, 66);
                double u = (x - cx) * Math.cos(ang) + (z - cz) * Math.sin(ang), w = -(x - cx) * Math.sin(ang) + (z - cz) * Math.cos(ang);
                double dd = Math.hypot(u / along, w / across) + 0.28 * g.n4.get(x / 2.2 + i * 7, z / 2.2 + j * 7);
                double s = dd < 1 ? 1 - 0.3 * dd * dd : 0.7 * Math.exp(-(dd - 1) * 3.5);
                if (s > best) { best = s; cs = section(cx, cz, g.hash(i, 3, j, 64)); ch = g.hash(i, 4, j, 65); }
            }
            double p = SCATTER * 0.5 + PEAK * best;
            if (hf >= p) {
                if (sec == 2 && hf < p + 0.2) plan.set(x, y, z, dress.plant(LITTER, x, y, z));
                else if (hf > 0.95) plan.set(x, y, z, dress.plant(GAP, x, y, z));
                return true;
            }
            String pick = best > 0.55 ? Palette.pick(mix(cs, layer), ch) : Palette.pick(mix(sec, 0), hs);
            // Two-high plants stand alone: one now and then in a drift's heart, never a row of them.
            if (TWO_HIGH.contains(pick)) {
                if (best < 0.9 || g.hash(x, y, z, 67) > 0.18 || !dress.air(x, y + 1, z) || g.inZoneButPool(x, y + 1, z)) pick = lowFallback(sec, hs);
                else {
                    plan.set(x, y, z, "minecraft:" + pick + "[half=lower]");
                    plan.set(x, y + 1, z, "minecraft:" + pick + "[half=upper]");
                    return true;
                }
            }
            plan.set(x, y, z, dress.plant(pick, x, y, z));
            return true;
        }
        int gx = (int) Math.floor(x / CLUMP), gz = (int) Math.floor(z / CLUMP);
        for (int i = gx - 1; i <= gx + 1; i++) for (int j = gz - 1; j <= gz + 1; j++) {
            if (g.hash(i, 1, j, 62) < EMPTY) continue;
            double cx = (i + 0.1 + 0.8 * g.hash(i, 0, j, 60)) * CLUMP, cz = (j + 0.1 + 0.8 * g.hash(i, 0, j, 61)) * CLUMP;
            double r = 0.9 + 2.3 * Math.pow(g.hash(i, 2, j, 63), 1.3);
            double dd = Math.hypot(x - cx, z - cz) / r, s = Math.exp(-dd * dd);
            if (s > best) { best = s; cs = section(cx, cz, g.hash(i, 3, j, 64)); ch = g.hash(i, 4, j, 65); }
        }
        double p = SCATTER + PEAK * best;
        if (hf >= p) {
            // Breathing room: bare moss, the odd carpet, and leaf litter where the roots are.
            if (sec == 2 && hf < p + 0.3) plan.set(x, y, z, dress.plant(LITTER, x, y, z));
            else if (hf > 0.93) plan.set(x, y, z, dress.plant(GAP, x, y, z));
            return true;
        }
        String pick = best > 0.45 && hs < 0.8 ? Palette.pick(mix(cs, layer), ch) : Palette.pick(mix(sec, layer), hs);
        if (TWO_HIGH.contains(pick)) {
            if (!dress.air(x, y + 1, z) || g.inZoneButPool(x, y + 1, z)) pick = lowFallback(sec, hs);
            else {
                plan.set(x, y, z, "minecraft:" + pick + "[half=lower]");
                plan.set(x, y + 1, z, "minecraft:" + pick + "[half=upper]");
                return true;
            }
        }
        plan.set(x, y, z, dress.plant(pick, x, y, z));
        return true;
    }

    /** A one-high plant from the section's low mix, for when a tall one has no room. */
    static String lowFallback(int sec, double h) {
        for (int i = 0; i < 4; i++) {
            String p = Palette.pick(mix(sec, 0), (h + i * 0.29) % 1);
            if (!TWO_HIGH.contains(p)) return p;
        }
        return "short_grass";
    }

    static String dressFlat(String n) {
        return n.equals("leaf_litter") || n.equals("pink_petals") || n.equals("wildflowers") ? "minecraft:moss_carpet" : CaveGen.mc(n);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Lantern posts: a mud brick post with a lantern on it beside each destination and at each path's main bend.

    void posts(CaveDress dress) {
        if (POSTS <= 0) return;
        CavePlan plan = g.plan;
        String post = CaveGen.mc(POST) + "[east=none,north=none,south=none,up=true,waterlogged=false,west=none]";
        List<int[]> placed = new ArrayList<>();
        for (double[] a : accents) {
            int bx = -1, bz = -1; double bestS = 1e9;
            for (int x = (int) a[0] - (int) a[3] - 5; x <= a[0] + a[3] + 5; x++) for (int z = (int) a[1] - (int) a[3] - 5; z <= a[1] + a[3] + 5; z++) {
                if (x < 2 || z < 2 || x >= CaveGen.W - 2 || z >= CaveGen.D - 2 || g.kind[x][z] == 0 || paved[x][z]) continue;
                if (edgeD[x][z] < 1.4 || edgeD[x][z] > 2.3) continue;
                int f = g.floor[x][z];
                if (!g.isRock(x, f, z) || Blocks.water(plan.get(x, f, z)) || dress.poolSide(x, f + 1, z)) continue;
                String at = plan.get(x, f + 1, z), up = plan.get(x, f + 2, z);
                if (!(at.equals(Blocks.AIR) || Blocks.passable(at)) || at.contains("half=") || !up.equals(Blocks.AIR) || !plan.get(x, f + 3, z).equals(Blocks.AIR)) continue;
                if (!dress.reachable(x, f + 1, z) && !Blocks.passable(at)) continue;
                if (g.inZone(x, f + 1, z) || g.inZone(x, f + 2, z) || g.inGateBox(x, f + 1, z)) continue;
                // A post stands clear: nothing solid beside it that could lift a player onto the lantern.
                boolean boxed = false;
                for (int dx = -1; dx <= 1 && !boxed; dx++) for (int dz = -1; dz <= 1 && !boxed; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int nx = x + dx, nz = z + dz;
                    if (g.kind[nx][nz] == 0 || g.floor[nx][nz] > f) { boxed = true; break; }
                    for (int y = f + 1; y <= f + 3; y++) {
                        String b = plan.get(nx, y, nz);
                        if (!b.equals(Blocks.AIR) && !Blocks.passable(b)) boxed = true;
                    }
                }
                if (boxed) continue;
                boolean close = false;
                for (int[] q : placed) if (Math.hypot(q[0] - x, q[1] - z) < 9) close = true;
                if (close) continue;
                double s = Math.abs(Math.hypot(x - a[0], z - a[1]) - (a[3] + 1)) + g.hash(x, 0, z, 81);
                if (s < bestS) { bestS = s; bx = x; bz = z; }
            }
            if (bx < 0) continue;
            int f = g.floor[bx][bz];
            plan.set(bx, f + 1, bz, post);
            plan.set(bx, f + 2, bz, CaveGen.mc(LAMPS.get(posts % LAMPS.size())) + "[hanging=false,waterlogged=false]");
            placed.add(new int[] {bx, bz});
            posts++;
        }
        plan.facts.put("lantern posts", posts);
        plan.facts.put("garden cells fern/ember/root", sectionCells[0] + "/" + sectionCells[1] + "/" + sectionCells[2]);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Crowns: what a tall grove tree wears, by the warmth where it stands.

    /** 0 cool crown, 1 turning crown, 2 warm (red) crown. Round 7: each is worn whole by its tree, never mixed in specks. */
    int crown(int x, int z) {
        double w = warmth(x, z) + (g.hash(x, 0, z, 82) - 0.5) * 0.12;
        return w < CROWN_LOW ? 0 : w > CROWN_HIGH ? 2 : 1;
    }

    String stem(int x, int z, String fallback) {
        if (STEMS.isEmpty()) return CaveGen.mc(fallback);
        return CaveGen.upright(STEMS.get((int) (g.hash(x, 0, z, 83) * STEMS.size())));
    }
}
