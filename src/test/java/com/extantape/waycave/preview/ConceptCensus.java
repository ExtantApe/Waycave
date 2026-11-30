package com.extantape.waycave.preview;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Scratch: a finer color census for the shared-palette concepts. Counts visible faces like Census does. */
public final class ConceptCensus {
    private ConceptCensus() {}

    public static final String[] FAMILIES = {"green", "red", "orange", "gold", "grey", "brown", "pale", "teal", "pink"};

    static final Set<String> LIVING = Set.of("moss_block", "moss_carpet", "pale_moss_block", "pale_moss_carpet", "mossy_cobblestone",
        "mossy_cobblestone_wall", "fern", "short_grass", "azalea", "flowering_azalea", "azalea_leaves", "flowering_azalea_leaves",
        "cherry_leaves", "cave_vines", "cave_vines_plant", "weeping_vines", "weeping_vines_plant", "pale_hanging_moss",
        "hanging_roots", "spore_blossom", "small_dripleaf", "firefly_bush", "crimson_roots", "red_mushroom", "brown_mushroom",
        "open_eyeblossom", "leaf_litter", "torchflower", "poppy", "orange_tulip", "red_tulip", "crimson_fungus", "short_dry_grass",
        "red_mushroom_block", "brown_mushroom_block", "mushroom_stem", "nether_wart_block", "shroomlight", "glow_lichen",
        "rooted_dirt", "crimson_hyphae", "pale_oak_wood", "large_fern", "tall_grass", "bush", "rose_bush",
        "mangrove_wood", "dark_oak_wood", "spruce_wood", "jungle_wood", "podzol", "coarse_dirt",
        // Scratch (round 5)
        "warped_wart_block", "warped_hyphae", "warped_roots", "nether_sprouts", "warped_fungus", "crimson_nylium", "warped_nylium",
        "grass_block", "mangrove_leaves", "jungle_leaves", "bamboo_block", "stripped_bamboo_block", "cherry_wood", "pink_petals",
        "wildflowers", "pitcher_plant", "peony", "lilac", "dead_bush", "tall_dry_grass", "lily_pad", "blue_orchid", "cornflower",
        "allium", "azure_bluet", "oxeye_daisy", "dandelion", "lily_of_the_valley", "sea_pickle", "verdant_froglight");

    public static String family(String data) {
        String n = Blocks.name(data);
        if (n.startsWith("cave_vines")) return data.contains("berries=true") ? "orange" : "green";
        return switch (n) {
            case "moss_block", "moss_carpet", "mossy_cobblestone", "mossy_cobblestone_wall", "fern", "short_grass", "azalea",
                 "azalea_leaves", "small_dripleaf", "verdant_froglight", "grass_block", "firefly_bush", "green_terracotta",
                 "large_fern", "tall_grass", "bush", "mangrove_leaves", "jungle_leaves", "bamboo_block", "lily_pad" -> "green";
            case "red_terracotta", "red_mushroom_block", "red_mushroom", "crimson_roots", "nether_wart_block", "weeping_vines",
                 "weeping_vines_plant", "crimson_hyphae", "crimson_fungus", "poppy", "red_tulip", "granite", "granite_wall", "rose_bush",
                 "crimson_nylium", "red_nether_bricks", "red_nether_brick_wall", "red_nether_brick_slab", "red_nether_brick_stairs" -> "red";
            case "orange_terracotta", "shroomlight", "red_sandstone", "smooth_red_sandstone", "red_sandstone_wall", "resin_block",
                 "leaf_litter", "torchflower", "orange_tulip", "open_eyeblossom",
                 "resin_bricks", "resin_brick_wall", "resin_brick_slab", "resin_brick_stairs", "chiseled_resin_bricks" -> "orange";
            case "sandstone", "smooth_sandstone", "yellow_terracotta", "ochre_froglight", "glowstone", "honeycomb_block", "bone_block",
                 "mushroom_stem", "white_terracotta", "short_dry_grass", "sandstone_wall", "lantern",
                 "stripped_bamboo_block", "bamboo_mosaic", "bamboo_mosaic_slab", "dandelion", "wildflowers", "tall_dry_grass" -> "gold";
            case "stone", "andesite", "polished_andesite", "tuff", "polished_tuff", "deepslate", "cobbled_deepslate", "polished_deepslate",
                 "cobblestone", "smooth_basalt", "basalt", "blackstone", "tuff_wall", "andesite_wall", "cobblestone_wall", "tuff_slab",
                 "polished_blackstone", "polished_blackstone_wall", "polished_blackstone_bricks", "polished_blackstone_brick_wall",
                 "chiseled_polished_blackstone", "blackstone_wall", "iron_chain" -> "grey";
            case "terracotta", "brown_terracotta", "packed_mud", "coarse_dirt", "dripstone_block", "pointed_dripstone", "hanging_roots",
                 "rooted_dirt", "brown_mushroom_block", "brown_mushroom", "mud_bricks", "dirt", "muddy_mangrove_roots", "mud_brick_slab",
                 "mud_brick_wall", "mangrove_wood", "dark_oak_wood", "spruce_wood", "jungle_wood", "podzol", "packed_mud_slab",
                 "soul_soil", "dead_bush", "cherry_wood" -> "brown";
            case "calcite", "pale_moss_block", "pale_moss_carpet", "pale_hanging_moss", "sea_lantern", "glow_lichen", "sea_pickle",
                 "diorite", "diorite_wall", "pale_oak_wood", "clay",
                 "polished_diorite", "polished_diorite_slab", "polished_diorite_stairs", "end_stone", "end_stone_bricks", "end_stone_brick_wall",
                 "end_stone_brick_slab", "oxeye_daisy", "lily_of_the_valley", "azure_bluet", "smooth_quartz", "end_rod" -> "pale";
            case "prismarine", "dark_prismarine", "cyan_terracotta",
                 "warped_wart_block", "warped_hyphae", "warped_roots", "nether_sprouts", "warped_fungus", "warped_nylium", "pitcher_plant",
                 "blue_orchid", "cornflower", "prismarine_bricks", "prismarine_wall", "soul_lantern" -> "teal";
            case "pearlescent_froglight", "flowering_azalea", "flowering_azalea_leaves", "spore_blossom", "cherry_leaves",
                 "amethyst_block", "amethyst_cluster",
                 "pink_petals", "allium", "lilac", "peony" -> "pink";
            default -> "other:" + n;
        };
    }

    public record Shares(Map<String, Double> families, Map<String, Double> blocks, double living, double faces) {}

    public static Shares of(CavePlan p) {
        Map<String, Double> fam = new LinkedHashMap<>(), blk = new LinkedHashMap<>();
        for (String f : FAMILIES) fam.put(f, 0.0);
        double faces = 0, living = 0;
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int y = 0; y < p.h; y++) for (int z = 0; z < p.d; z++) for (int x = 0; x < p.w; x++) {
            if (p.isVoid(x, y, z) || Census.inGate(p, x, y, z)) continue;
            String b = p.get(x, y, z), n = Blocks.name(b);
            if (n.equals("air") || n.equals("light") || n.equals("water")) continue;
            double seen = 0;
            if (Blocks.passable(b)) seen = 1;
            else for (int[] d : dirs) {
                String o = p.get(x + d[0], y + d[1], z + d[2]);
                if (!o.equals(CavePlan.VOID) && (Blocks.passable(o) || Blocks.water(o))) seen++;
            }
            if (seen == 0) continue;
            fam.merge(family(b), seen, Double::sum);
            String key = n.startsWith("cave_vines") ? (b.contains("berries=true") ? "cave_vines (berries)" : "cave_vines") : n.replace("_plant", "");
            blk.merge(key, seen, Double::sum);
            if (LIVING.contains(n) || n.startsWith("cave_vines")) living += seen;
            faces += seen;
        }
        final double f = faces;
        fam.replaceAll((k, v) -> v / f);
        blk.replaceAll((k, v) -> v / f);
        return new Shares(fam, blk, living / faces, faces);
    }

    /**
     * Safety checks for a concept, as one line: every destination reached by walking alone (no step up over 0.6, which a
     * player climbs without jumping), drops of two or more, traps, spots under light 9, and decoration in clear zones.
     */
    /** Debug: a height map of a region, upper case where walking reaches, lower case where it doesn't. */
    public static String walkMap(CavePlan p, int x0, int z0, int x1, int z1) {
        Checks.Grid g = Checks.of(p);
        Checks.Result gentle = gentle(g, p.spawn, 1, p.h - 2);
        StringBuilder sb = new StringBuilder("     ");
        for (int x = x0; x <= x1; x++) sb.append(x % 10);
        sb.append('\n');
        for (int z = z0; z <= z1; z++) {
            sb.append(String.format("%4d ", z));
            for (int x = x0; x <= x1; x++) {
                var st = Checks.stands(g, x, z, 1, p.h - 2);
                if (st.isEmpty()) { sb.append('#'); continue; }
                Checks.Stand b = st.get(0);
                for (Checks.Stand c : st) if (gentle.reached().containsKey(c.key())) { b = c; break; }
                int hgt = (int) Math.floor(b.sh()) % 26;
                boolean ok = gentle.reached().containsKey(b.key());
                String under = p.get(x, b.fy() - (b.sh() > b.fy() + 0.25 ? 0 : 1), z);
                boolean path = under.contains("packed_mud") || under.contains("coarse_dirt") || under.contains("mud_brick");
                sb.append(path ? (ok ? (char) ('0' + hgt % 10) : (char) ('0' + hgt % 10)) : (char) ((ok ? 'A' : 'a') + hgt));
                if (path && !ok) sb.setCharAt(sb.length() - 1, "~`+=-_;:<>".charAt(hgt % 10));
            }
            sb.append('\n');
        }
        for (var e : p.targets.entrySet()) sb.append(e.getKey()).append(' ').append(java.util.Arrays.toString(e.getValue())).append('\n');
        return sb.toString();
    }

    public static String checks(CavePlan p) {
        Checks.Grid g = Checks.of(p);
        Checks.Result gentle = gentle(g, p.spawn, 1, p.h - 2);
        StringBuilder sb = new StringBuilder();
        int missed = 0;
        for (var e : p.targets.entrySet()) {
            int[] t = e.getValue();
            boolean ok = gentle.reaches(t[0], t[1], t[2]);
            if (!ok) missed++;
            sb.append(e.getKey()).append(ok ? "=walk " : "=NO ");
        }
        Checks.Result jump = Checks.reach(g, p.spawn, true, 1, p.h - 2);
        Light l = Light.of(p);
        int dark = Checks.dark(g, jump, c -> l.get(c[0], c[1], c[2]), Light.MIN).size();
        int haz = Checks.hazards(g, 0, 0, 0, p.w - 1, p.h - 1, p.d - 1).size();
        int zones = Checks.zoneProblems(g, p.clearZones).size();
        // Where walking stops: a reached stand next to an unreached one that is a jump up (0.6 to 1.25).
        java.util.List<String> walls = new java.util.ArrayList<>();
        for (Checks.Stand a : gentle.reached().values()) for (int[] dd : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
            for (Checks.Stand b : Checks.stands(g, a.x() + dd[0], a.z() + dd[1], 1, p.h - 2))
                if (b.sh() - a.sh() > 0.6 && b.sh() - a.sh() <= 1.25 && !gentle.reached().containsKey(b.key()) && jump.reached().containsKey(b.key()))
                    walls.add(a.x() + "," + a.z() + "@" + a.sh() + "->" + b.sh());
        return String.format("targetsMissedWalking=%d %s| drops=%d hazards=%d darkSpots=%d zoneProblems=%d walkStands=%d jumpStands=%d jumpOnlyEdges=%d %s | drops: %s",
            missed, sb, jump.drops().size(), haz, dark, zones, gentle.reached().size(), jump.reached().size(), walls.size(),
            walls.stream().limit(6).toList(), jump.drops().stream().limit(4).toList());
    }

    /** Like Checks.reach in walk mode, but a step up is at most 0.6 (a player's step height) and a step down at most 1. */
    static Checks.Result gentle(Checks.Grid g, int[] start, int y0, int y1) {
        java.util.Map<Long, Checks.Stand> seen = new java.util.HashMap<>();
        java.util.ArrayDeque<Checks.Stand> q = new java.util.ArrayDeque<>();
        for (Checks.Stand s : Checks.stands(g, start[0], start[2], y0, y1)) if (s.fy() == start[1]) { seen.put(s.key(), s); q.add(s); }
        java.util.Map<Long, java.util.List<Checks.Stand>> cache = new java.util.HashMap<>();
        while (!q.isEmpty()) {
            Checks.Stand a = q.poll();
            for (int[] dd : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = a.x() + dd[0], nz = a.z() + dd[1];
                for (Checks.Stand b : cache.computeIfAbsent(Checks.key(nx, 0, nz), k -> Checks.stands(g, nx, nz, y0, y1))) {
                    double diff = b.sh() - a.sh();
                    if (diff > 0.6 + 1e-6 || diff < -1.0 - 1e-6) continue;
                    if (diff < 0 && !Checks.clear(g, nx, nz, Integer.MIN_VALUE, b.sh(), a.sh() + 1.79)) continue;
                    if (diff > 0 && !Checks.clear(g, a.x(), a.z(), Integer.MIN_VALUE, a.sh(), b.sh() + 1.79)) continue;
                    if (seen.putIfAbsent(b.key(), b) == null) q.add(b);
                }
            }
        }
        return new Checks.Result(seen, java.util.List.of());
    }

    /** The blocks inside the gate's box, so the gate's own look can be compared with the rock behind it. */
    public static Map<String, Integer> gateBlocks(CavePlan p) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int y = 0; y < p.h; y++) for (int z = 0; z < p.d; z++) for (int x = 0; x < p.w; x++) {
            if (p.isVoid(x, y, z) || !Census.inGate(p, x, y, z)) continue;
            String b = p.get(x, y, z);
            if (Blocks.passable(b) || Blocks.water(b) || Blocks.name(b).equals("air")) continue;
            out.merge(b, 1, Integer::sum);
        }
        return out;
    }
}
