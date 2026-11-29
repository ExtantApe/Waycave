package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A named set of blocks for a cave: rock bands, floor, scattered blocks, rare seams, what glows, and the lip on drops.
 * Palettes are data (palettes.yml), so a server can add its own. Every block must be on the safe list below; a palette
 * naming anything else is refused as a whole, so a typo or an unsafe block can never reach the cave.
 */
public record Palette(String id, String label, List<String> strata, Map<String, Double> floor, Map<String, Double> speckle,
                      Map<String, Double> rare, List<String> column, List<String> landmark, String lip, String poolBed,
                      Map<String, Double> glow, boolean dripstone, String veins, String fungusCap, String fungusLight,
                      List<String> particles, List<String> sounds) {

    /**
     * Blocks a palette may use: found underground or in other dimensions, and none of them falls, burns, flows, hurts,
     * spawns anything, opens a menu, teleports or is worth taking. Gravel, sand and powder fall; netherrack burns
     * forever; magma, ice and soul sand hurt or slide; ores and metal blocks are valuables; budding amethyst grows.
     */
    public static final Set<String> SAFE_SOLID = Set.of(
        "stone", "cobblestone", "mossy_cobblestone", "andesite", "diorite", "granite", "polished_andesite", "polished_diorite",
        "polished_granite", "tuff", "polished_tuff", "calcite", "dripstone_block", "deepslate", "cobbled_deepslate",
        "polished_deepslate", "smooth_basalt", "basalt", "polished_basalt", "blackstone", "polished_blackstone", "moss_block",
        "rooted_dirt", "clay", "packed_mud", "coarse_dirt", "dirt", "grass_block", "sculk", "amethyst_block", "bedrock",
        "obsidian", "crying_obsidian", "end_stone", "purpur_block", "prismarine", "dark_prismarine", "prismarine_bricks",
        "warped_nylium", "crimson_nylium", "soul_soil", "shroomlight", "glowstone", "sea_lantern", "ochre_froglight",
        "verdant_froglight", "pearlescent_froglight", "terracotta", "white_terracotta", "orange_terracotta", "red_terracotta",
        "yellow_terracotta", "brown_terracotta", "light_gray_terracotta", "sandstone", "smooth_sandstone", "red_sandstone",
        "smooth_red_sandstone", "snow_block", "mud_bricks", "bone_block", "nether_wart_block", "warped_wart_block",
        "mycelium", "podzol", "quartz_block");
    /** Lips: walls are 1.5 blocks high, so nobody jumps over one. */
    public static final Set<String> SAFE_LIP = Set.of("cobblestone_wall", "mossy_cobblestone_wall", "tuff_wall",
        "cobbled_deepslate_wall", "blackstone_wall", "andesite_wall", "diorite_wall", "granite_wall", "end_stone_brick_wall",
        "prismarine_wall", "red_sandstone_wall", "sandstone_wall", "mud_brick_wall", "polished_tuff_wall",
        "polished_deepslate_wall", "polished_blackstone_wall");
    /** What may glow or hang: decorations with no menu, damage or growth (random ticks are off in the preview). */
    public static final Set<String> SAFE_GLOW = Set.of("glow_lichen", "cave_vines", "sea_pickle", "amethyst_cluster",
        "spore_blossom", "hanging_roots", "end_rod", "shroomlight", "glowstone", "sea_lantern", "ochre_froglight",
        "verdant_froglight", "pearlescent_froglight", "crying_obsidian", "weeping_vines");

    /** Ambient particles a palette may name: soft, slow and few. Nothing that flashes. */
    public static final Set<String> SAFE_PARTICLES = Set.of("falling_water", "dripping_water", "falling_dripstone_water",
        "spore_blossom_air", "falling_spore_blossom", "end_rod", "glow", "white_ash", "mycelium", "warped_spore",
        "crimson_spore", "reverse_portal", "falling_obsidian_tear");
    /** Ambient sounds by friendly name, each a quiet vanilla sound. No cave moods, growls or anything sudden. */
    public static final Map<String, String> SAFE_SOUNDS = Map.of(
        "drip", "block.pointed_dripstone.drip_water", "chime", "block.amethyst_block.chime", "trickle", "block.water.ambient",
        "hum", "block.beacon.ambient", "bubble", "block.bubble_column.upwards_ambient", "rustle", "block.azalea_leaves.step",
        "glimmer", "block.amethyst_cluster.step");

    public static List<String> problems(Palette p) {
        List<String> out = new ArrayList<>();
        if (p.strata.isEmpty()) out.add(p.id + ": strata is empty");
        if (p.floor.isEmpty()) out.add(p.id + ": floor is empty");
        List<String> solids = new ArrayList<>(p.strata);
        solids.addAll(p.floor.keySet()); solids.addAll(p.speckle.keySet()); solids.addAll(p.rare.keySet());
        solids.addAll(p.column); solids.addAll(p.landmark); solids.add(p.poolBed);
        for (String s : solids) if (!SAFE_SOLID.contains(s)) out.add(p.id + ": " + s + " isn't on the safe block list");
        if (!SAFE_LIP.contains(p.lip)) out.add(p.id + ": lip " + p.lip + " must be a wall from the safe list");
        for (String g : p.glow.keySet()) if (!SAFE_GLOW.contains(g)) out.add(p.id + ": glow " + g + " isn't on the safe list");
        if (p.column.isEmpty() || p.landmark.isEmpty()) out.add(p.id + ": column and landmark need at least one block");
        for (String b : java.util.Arrays.asList(p.veins, p.fungusCap, p.fungusLight))
            if (b != null && !SAFE_SOLID.contains(b)) out.add(p.id + ": " + b + " isn't on the safe block list");
        if ((p.fungusCap == null) != (p.fungusLight == null)) out.add(p.id + ": fungus needs both cap and light");
        for (String x : p.particles) if (!SAFE_PARTICLES.contains(x)) out.add(p.id + ": particle " + x + " isn't on the safe list");
        for (String x : p.sounds) if (!SAFE_SOUNDS.containsKey(x)) out.add(p.id + ": sound " + x + " isn't on the safe list");
        return out;
    }

    /** Reads one palette from its YAML map. Missing optional parts default to empty or plain stone. */
    @SuppressWarnings("unchecked")
    public static Palette read(String id, Map<String, Object> m) {
        return new Palette(id, String.valueOf(m.getOrDefault("label", id)), strings(m.get("strata")), weights(m.get("floor")),
            weights(m.get("speckle")), weights(m.get("rare")), strings(m.get("column")), strings(m.get("landmark")),
            String.valueOf(m.getOrDefault("lip", "cobblestone_wall")), String.valueOf(m.getOrDefault("pool-bed", "clay")),
            weights(m.get("glow")), Boolean.TRUE.equals(m.getOrDefault("dripstone", Boolean.TRUE)), opt(m.get("veins")),
            m.get("fungus") instanceof Map<?, ?> f ? opt(f.get("cap")) : null, m.get("fungus") instanceof Map<?, ?> f2 ? opt(f2.get("light")) : null,
            m.get("ambient") instanceof Map<?, ?> a ? strings(a.get("particles")) : List.of(),
            m.get("ambient") instanceof Map<?, ?> a2 ? strings(a2.get("sounds")) : List.of());
    }

    private static String opt(Object o) { return o == null ? null : bare(o);
    }

    /** Reads every palette; ones with problems are left out and their problems added to the list. */
    @SuppressWarnings("unchecked")
    public static Map<String, Palette> readAll(Map<String, Object> root, List<String> problems) {
        Map<String, Palette> out = new LinkedHashMap<>();
        Object all = root.get("palettes");
        if (!(all instanceof Map<?, ?> map)) { problems.add("palettes.yml has no palettes: section"); return out; }
        for (Map.Entry<?, ?> e : map.entrySet()) {
            String id = String.valueOf(e.getKey());
            if (!id.matches("[a-z0-9_]{1,24}")) { problems.add(id + ": ids are lowercase letters, digits and _"); continue; }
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

    /** Picks from a weight map with a number in 0..1. */
    static String pick(Map<String, Double> w, double t) {
        double total = 0;
        for (double v : w.values()) total += v;
        double at = t * total;
        String last = null;
        for (Map.Entry<String, Double> e : w.entrySet()) { last = e.getKey(); at -= e.getValue(); if (at < 0) return last; }
        return last;
    }
}
