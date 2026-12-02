package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A named look for a cave: its rock layers, floor and growth, the plants that hang and the ones that stand, its light
 * sources and how they sit in the rock, its water, its signature feature and the color balance it aims for. Palettes
 * are data (palettes.yml), so a server can add its own. Every block must be on a safe list below; a palette naming
 * anything else is refused as a whole, so a typo or an unsafe block can never reach the cave.
 *
 * Weight maps pick a block by weight. Densities are 0..1. Missing optional parts are simply not drawn.
 */
public record Palette(String id, String label,
                      List<String> strata, double layerWidth, List<String> depths, String ribbon, Map<String, Double> patches, double patchSize,
                      Map<String, Double> rare, Map<String, Double> floor, Map<String, Double> carpet, double carpetCover,
                      List<String> column, List<String> landmark, String lip,
                      String water, String poolBed, Map<String, Double> poolGlints, String poolGlow, String poolEdge,
                      Map<String, Double> plants, double plantCover, Map<String, Double> overgrowth,
                      Map<String, Double> hang, double hangCover, String wallGlow, double wallGlowWidth, String wallMoss,
                      Map<String, Double> nests, Map<String, Double> nestTrim, double nestDensity, String cracks, double crackWidth,
                      String bracketCap, String bracketLight, String groveStem, List<String> groveCaps, String groveLight, String groveStrands,
                      boolean dripstone, String signature, Map<String, Double> colors,
                      List<String> particles, List<String> sounds, Map<String, Object> garden) {

    /**
     * Rock and solid blocks a palette may use: none of them falls, burns forever, flows, hurts, spawns anything, opens a
     * menu, teleports or is valuable. Gravel, sand and powder fall; netherrack burns forever; magma, ice and soul sand
     * hurt or slide; ores and metal blocks are valuables; budding amethyst grows.
     */
    public static final Set<String> SAFE_SOLID = Set.of(
        "stone", "cobblestone", "mossy_cobblestone", "andesite", "diorite", "granite", "polished_andesite", "polished_diorite",
        "polished_granite", "tuff", "polished_tuff", "calcite", "dripstone_block", "deepslate", "cobbled_deepslate",
        "polished_deepslate", "smooth_basalt", "basalt", "polished_basalt", "blackstone", "polished_blackstone", "moss_block",
        "pale_moss_block", "rooted_dirt", "clay", "packed_mud", "coarse_dirt", "dirt", "grass_block", "sculk", "amethyst_block",
        "bedrock", "obsidian", "crying_obsidian", "end_stone", "purpur_block", "prismarine", "dark_prismarine",
        "prismarine_bricks", "warped_nylium", "crimson_nylium", "soul_soil", "shroomlight", "glowstone", "sea_lantern",
        "ochre_froglight", "verdant_froglight", "pearlescent_froglight", "terracotta", "white_terracotta", "orange_terracotta",
        "red_terracotta", "yellow_terracotta", "brown_terracotta", "light_gray_terracotta", "green_terracotta",
        "cyan_terracotta", "sandstone", "smooth_sandstone", "red_sandstone", "smooth_red_sandstone", "snow_block",
        "mud_bricks", "bone_block", "nether_wart_block", "warped_wart_block", "mycelium", "podzol", "quartz_block",
        "red_mushroom_block", "brown_mushroom_block", "mushroom_stem", "crimson_hyphae", "stripped_crimson_hyphae",
        "pale_oak_wood", "mangrove_wood", "dark_oak_wood", "spruce_wood", "azalea_leaves", "flowering_azalea_leaves", "resin_block", "muddy_mangrove_roots", "honeycomb_block", "cherry_leaves",
        // Scratch (round 5): new rock, wood and leaf blocks for the Waygrove palettes. None burns forever, falls, flows or hurts.
        "warped_hyphae", "stripped_warped_hyphae", "bamboo_block", "stripped_bamboo_block", "jungle_wood", "cherry_wood", "acacia_wood",
        "jungle_leaves", "mangrove_leaves", "end_stone_bricks", "red_nether_bricks", "resin_bricks", "polished_blackstone_bricks",
        "bamboo_mosaic", "smooth_quartz",
        // Scratch (round 7): birch for the autumn crowns and stripped cherry for honey trunks.
        "birch_leaves", "stripped_birch_wood", "stripped_cherry_wood", "tuff_bricks",
        // Round 8: pale oak for the turning crowns of Palebloom, cut sandstone for gates, plain sculk ground.
        "pale_oak_leaves", "cut_sandstone", "stripped_spruce_wood");
    /** Lips: walls are 1.5 blocks high, so nobody jumps over one. */
    public static final Set<String> SAFE_LIP = Set.of("cobblestone_wall", "mossy_cobblestone_wall", "tuff_wall",
        "cobbled_deepslate_wall", "blackstone_wall", "andesite_wall", "diorite_wall", "granite_wall", "end_stone_brick_wall",
        "prismarine_wall", "red_sandstone_wall", "sandstone_wall", "mud_brick_wall", "polished_tuff_wall",
        "polished_deepslate_wall", "polished_blackstone_wall",
        "resin_brick_wall", "red_nether_brick_wall", "polished_blackstone_brick_wall");
    /**
     * Plants and small decorations: no menu, damage or growth (random ticks are off in the preview). Bushes, carpets and
     * small plants are walked through or over; azaleas are solid, so they only go where nobody can reach.
     */
    public static final Set<String> SAFE_DECOR = Set.of("glow_lichen", "cave_vines", "sea_pickle", "amethyst_cluster",
        "spore_blossom", "hanging_roots", "weeping_vines", "pale_hanging_moss", "moss_carpet", "pale_moss_carpet", "fern",
        "short_grass", "small_dripleaf", "azalea", "flowering_azalea", "firefly_bush", "crimson_roots", "red_mushroom",
        "brown_mushroom", "open_eyeblossom", "leaf_litter", "end_rod", "torchflower", "poppy", "orange_tulip", "red_tulip", "crimson_fungus", "short_dry_grass",
        "large_fern", "tall_grass", "rose_bush", "bush",
        // Scratch (round 5): new plants. All are walked through; none hurts, slows or climbs.
        "warped_roots", "nether_sprouts", "warped_fungus", "pink_petals", "wildflowers", "lily_of_the_valley", "blue_orchid",
        "cornflower", "allium", "azure_bluet", "oxeye_daisy", "dandelion", "peony", "lilac", "pitcher_plant", "dead_bush", "tall_dry_grass");
    /** Signature features a palette may name. */
    public static final Set<String> FEATURES = Set.of("willow", "maple", "greatcap", "broadcrown");
    /** Color families the census knows; see {@link Census#family}. */
    public static final Set<String> FAMILIES = Set.of("grey", "green", "pale", "lavender", "tan", "rust", "brown", "accent");

    /** Ambient particles a palette may name: soft, slow and few. Nothing that flashes. */
    public static final Set<String> SAFE_PARTICLES = Set.of("falling_water", "dripping_water", "falling_dripstone_water",
        "spore_blossom_air", "falling_spore_blossom", "end_rod", "glow", "white_ash", "mycelium", "warped_spore",
        "crimson_spore", "reverse_portal", "falling_obsidian_tear");
    /** Ambient sounds by friendly name, each a quiet vanilla sound. No cave moods, growls or anything sudden. */
    public static final Map<String, String> SAFE_SOUNDS = Map.of(
        "drip", "block.pointed_dripstone.drip_water", "chime", "block.amethyst_block.chime", "trickle", "block.water.ambient",
        "hum", "block.beacon.ambient", "bubble", "block.bubble_column.upwards_ambient", "rustle", "block.azalea_leaves.step",
        "glimmer", "block.amethyst_cluster.step");

    /** Every solid block the palette names, for the safe-list check. */
    public List<String> solids() {
        List<String> s = new ArrayList<>(strata);
        s.addAll(depths); s.addAll(patches.keySet()); s.addAll(rare.keySet()); s.addAll(floor.keySet()); s.addAll(column);
        s.addAll(landmark); s.add(poolBed); s.addAll(poolGlints.keySet()); s.addAll(nests.keySet()); s.addAll(groveCaps);
        for (String b : java.util.Arrays.asList(ribbon, wallMoss, cracks, bracketCap, bracketLight, groveStem, groveLight))
            if (b != null) s.add(b);
        return s;
    }

    public List<String> decor() {
        List<String> s = new ArrayList<>(carpet.keySet());
        s.addAll(plants.keySet()); s.addAll(overgrowth.keySet()); s.addAll(hang.keySet()); s.addAll(nestTrim.keySet());
        for (String b : java.util.Arrays.asList(wallGlow, poolGlow, poolEdge, groveStrands)) if (b != null) s.add(b);
        return s;
    }

    public static List<String> problems(Palette p) {
        List<String> out = new ArrayList<>();
        if (p.strata.isEmpty()) out.add(p.id + ": strata is empty");
        if (p.floor.isEmpty()) out.add(p.id + ": floor is empty");
        if (p.column.isEmpty() || p.landmark.isEmpty()) out.add(p.id + ": column and landmark need at least one block");
        for (String s : p.solids()) if (!SAFE_SOLID.contains(s)) out.add(p.id + ": " + s + " isn't on the safe block list");
        for (String s : p.decor()) if (!SAFE_DECOR.contains(s)) out.add(p.id + ": " + s + " isn't on the safe plant list");
        if (!SAFE_LIP.contains(p.lip)) out.add(p.id + ": lip " + p.lip + " must be a wall from the safe list");
        if (!p.water.equals("pool") && !p.water.equals("stream")) out.add(p.id + ": water is pool or stream");
        if ((p.bracketCap == null) != (p.bracketLight == null)) out.add(p.id + ": brackets need both cap and light");
        if ((p.groveStem == null) != p.groveCaps.isEmpty() || (p.groveStem == null) != (p.groveLight == null))
            out.add(p.id + ": grove needs stem, caps and light");
        if (p.signature != null && !FEATURES.contains(p.signature)) out.add(p.id + ": no signature feature called " + p.signature);
        for (String f : p.colors.keySet()) if (!FAMILIES.contains(f)) out.add(p.id + ": no color family called " + f);
        for (String x : p.particles) if (!SAFE_PARTICLES.contains(x)) out.add(p.id + ": particle " + x + " isn't on the safe list");
        for (String x : p.sounds) if (!SAFE_SOUNDS.containsKey(x)) out.add(p.id + ": sound " + x + " isn't on the safe list");
        return out;
    }

    /** Reads one palette from its YAML map. */
    public static Palette read(String id, Map<String, Object> m) {
        Map<?, ?> pool = sub(m, "water"), grove = sub(m, "grove"), brackets = sub(m, "brackets"), amb = sub(m, "ambient");
        return new Palette(id, String.valueOf(m.getOrDefault("label", id)),
            strings(m.get("strata")), num(m.get("layer-width"), 1), strings(m.get("depths")), opt(m.get("ribbon")), weights(m.get("patches")), num(m.get("patch-size"), 1),
            weights(m.get("rare")), weights(m.get("floor")), weights(m.get("carpet")), num(m.get("carpet-cover"), 0),
            strings(m.get("column")), strings(m.get("landmark")), String.valueOf(m.getOrDefault("lip", "cobblestone_wall")),
            pool.get("shape") == null ? "pool" : bare(pool.get("shape")), pool.get("bed") == null ? "clay" : bare(pool.get("bed")),
            weights(pool.get("glints")), opt(pool.get("glow")), opt(pool.get("edge")),
            weights(m.get("plants")), num(m.get("plant-cover"), 0), weights(m.get("overgrowth")),
            weights(m.get("hang")), num(m.get("hang-cover"), 0.5), opt(m.get("wall-glow")), num(m.get("wall-glow-width"), 0.05), opt(m.get("wall-moss")),
            weights(m.get("nests")), weights(m.get("nest-trim")), num(m.get("nest-density"), 0.03), opt(m.get("cracks")), num(m.get("crack-width"), 0.03),
            opt(brackets.get("cap")), opt(brackets.get("light")), opt(grove.get("stem")), strings(grove.get("caps")), opt(grove.get("light")), opt(grove.get("strands")),
            Boolean.TRUE.equals(m.getOrDefault("dripstone", Boolean.FALSE)), opt(m.get("signature")), weights(m.get("colors")),
            strings(amb.get("particles")), strings(amb.get("sounds")), garden(m.get("garden")));
    }

    /**
     * The optional garden section: paved, gently sloped paths with slabs at every rise, plus lawns and trees. Data
     * only; it is checked against the garden's safe lists before the palette is accepted.
     */
    private static Map<String, Object> garden(Object o) {
        if (o == null) return null;
        if (!(o instanceof Map<?, ?> g)) throw new IllegalArgumentException("garden: must be a section");
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : g.entrySet()) copy.put(String.valueOf(e.getKey()), e.getValue());
        CaveGen.checkGarden(copy);
        return java.util.Collections.unmodifiableMap(copy);
    }

    private static Map<?, ?> sub(Map<String, Object> m, String k) { return m.get(k) instanceof Map<?, ?> s ? s : Map.of(); }

    private static double num(Object o, double dflt) { return o instanceof Number n ? n.doubleValue() : dflt; }

    private static String opt(Object o) { return o == null ? null : bare(o); }

    /** Reads every palette; ones with problems are left out and their problems added to the list. */
    @SuppressWarnings("unchecked")
    public static Map<String, Palette> readAll(Map<String, Object> root, List<String> problems) {
        Map<String, Palette> out = new LinkedHashMap<>();
        Object all = root.get("palettes");
        if (!(all instanceof Map<?, ?> map)) { problems.add("palettes.yml has no palettes: section"); return out; }
        for (Map.Entry<?, ?> e : map.entrySet()) {
            String id = String.valueOf(e.getKey());
            // A hyphen joins words (warpglow-full) but never starts an id, so /cavepreview build never mistakes one for a
            // negative seed.
            if (!id.matches("[a-z0-9_][a-z0-9_-]{0,23}")) { problems.add(id + ": ids are lowercase letters, digits, _ and - (not first), up to 24"); continue; }
            if (!(e.getValue() instanceof Map<?, ?> body)) { problems.add(id + ": not a section"); continue; }
            Palette p;
            try { p = read(id, (Map<String, Object>) body); } catch (RuntimeException ex) { problems.add(id + ": " + ex.getMessage()); continue; }
            List<String> bad = problems(p);
            if (bad.isEmpty()) out.put(id, p); else problems.addAll(bad);
        }
        return out;
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object x : l) out.add(bare(x));
        else if (o != null) out.add(bare(o));
        return out;
    }

    private static Map<String, Double> weights(Object o) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (o instanceof Map<?, ?> m) for (Map.Entry<?, ?> e : m.entrySet()) out.put(bare(e.getKey()), ((Number) e.getValue()).doubleValue());
        else if (o instanceof List<?> l) for (Object x : l) out.put(bare(x), 1.0);
        return out;
    }

    private static String bare(Object o) {
        String s = String.valueOf(o).trim().toLowerCase(java.util.Locale.ROOT);
        return s.startsWith("minecraft:") ? s.substring(10) : s;
    }

    /** Picks from a weight map with a number in 0..1. Null for an empty map. */
    static String pick(Map<String, Double> w, double t) {
        double total = 0;
        for (double v : w.values()) total += v;
        double at = t * total;
        String last = null;
        for (Map.Entry<String, Double> e : w.entrySet()) { last = e.getKey(); at -= e.getValue(); if (at < 0) return last; }
        return last;
    }
}
