package com.extantape.waycave.preview;

import java.util.Map;
import java.util.Set;

/**
 * What the plan needs to know about a block, from its data string ("minecraft:cave_vines[berries=true]"): how high a
 * player stands on it, whether light passes, how much light it gives, and whether it counts as hanging decoration that
 * clear zones keep away. Light is counted on the cautious side: anything not listed as see-through stops it.
 */
public final class Blocks {
    private Blocks() {}

    public static final String AIR = "minecraft:air";
    public static final String WATER = "minecraft:water";

    /** Plants a player walks through or over. Carpets count too: they are a sixteenth of a block, stepped over unseen. */
    static final Set<String> PLANTS = Set.of("cave_vines", "cave_vines_plant", "glow_lichen", "hanging_roots", "spore_blossom",
        "weeping_vines", "weeping_vines_plant", "pale_hanging_moss", "moss_carpet", "pale_moss_carpet", "fern", "short_grass",
        "small_dripleaf", "firefly_bush", "crimson_roots", "red_mushroom", "brown_mushroom", "open_eyeblossom", "leaf_litter", "torchflower", "poppy", "orange_tulip", "red_tulip", "crimson_fungus", "short_dry_grass",
        "large_fern", "tall_grass", "rose_bush", "bush",
        "warped_roots", "nether_sprouts", "warped_fungus", "pink_petals", "wildflowers", "lily_of_the_valley", "blue_orchid",
        "cornflower", "allium", "azure_bluet", "oxeye_daisy", "dandelion", "peony", "lilac", "pitcher_plant", "dead_bush", "tall_dry_grass");
    private static final Set<String> PASS = union(Set.of("air", "light"), PLANTS);
    private static final Set<String> SEE_THROUGH = union(Set.of("air", "light", "water", "pointed_dripstone",
        "lantern", "soul_lantern", "chain", "iron_chain", "sea_pickle", "amethyst_cluster", "end_rod"), PLANTS);
    /** Hanging or poking decoration that must stay out of gate and label zones. */
    private static final Set<String> HANGING = Set.of("cave_vines", "cave_vines_plant", "hanging_roots", "pointed_dripstone",
        "spore_blossom", "weeping_vines", "weeping_vines_plant", "end_rod", "amethyst_cluster", "glow_lichen", "pale_hanging_moss");
    private static final Map<String, Integer> GLOW = Map.ofEntries(Map.entry("lantern", 15), Map.entry("soul_lantern", 10),
        Map.entry("glow_lichen", 7), Map.entry("amethyst_cluster", 5), Map.entry("end_rod", 14), Map.entry("shroomlight", 15),
        Map.entry("glowstone", 15), Map.entry("sea_lantern", 15), Map.entry("ochre_froglight", 15),
        Map.entry("verdant_froglight", 15), Map.entry("pearlescent_froglight", 15), Map.entry("crying_obsidian", 10),
        Map.entry("firefly_bush", 2), Map.entry("brown_mushroom", 1));

    private static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> s = new java.util.HashSet<>(a);
        s.addAll(b);
        return Set.copyOf(s);
    }

    /** The bare name: "minecraft:tuff_wall[up=true]" gives "tuff_wall". */
    public static String name(String data) {
        int s = data.indexOf(':'), b = data.indexOf('[');
        return data.substring(s < 0 ? 0 : s + 1, b < 0 ? data.length() : b);
    }

    static boolean prop(String data, String keyValue) { return data.contains(keyValue); }

    public static boolean water(String data) {
        String n = name(data);
        return n.equals("water") || prop(data, "waterlogged=true");
    }

    /** True when a player walks through it (water counts: a 1-deep pool is waded). */
    public static boolean passable(String data) {
        String n = name(data);
        return PASS.contains(n) || n.equals("water") || (n.equals("sea_pickle") && data.contains("waterlogged=true"));
    }

    /** Height a player stands at on top of it, 0..1.5. Only meaningful when not passable. */
    public static double top(String data) {
        String n = name(data);
        if (n.endsWith("_wall") || n.endsWith("_fence")) return 1.5;
        if (n.endsWith("_slab")) return data.contains("type=top") || data.contains("type=double") ? 1 : 0.5;
        if (n.equals("moss_carpet")) return 0.0625;
        if (n.equals("sea_pickle")) return 0.375;
        return 1;
    }

    public static boolean seeThrough(String data) { String n = name(data); return SEE_THROUGH.contains(n) || n.endsWith("_fence"); }

    public static boolean hanging(String data) { return HANGING.contains(name(data)); }

    public static int glow(String data) {
        String n = name(data);
        if (n.equals("light")) {
            int i = data.indexOf("level=");
            return i < 0 ? 15 : Integer.parseInt(data.substring(i + 6).replaceAll("[^0-9].*", ""));
        }
        if (n.startsWith("cave_vines")) return data.contains("berries=true") ? 14 : 0;
        if (n.equals("sea_pickle")) {
            if (!data.contains("waterlogged=true")) return 0;
            int i = data.indexOf("pickles=");
            int c = i < 0 ? 1 : data.charAt(i + 8) - '0';
            return 3 + 3 * c;
        }
        return GLOW.getOrDefault(n, 0);
    }
}
