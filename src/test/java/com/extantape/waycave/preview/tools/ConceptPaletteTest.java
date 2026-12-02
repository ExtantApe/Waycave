package com.extantape.waycave.preview.tools;

import static org.junit.jupiter.api.Assertions.*;

import com.extantape.waycave.preview.Blocks;
import com.extantape.waycave.preview.CaveGen;
import com.extantape.waycave.preview.Checks;
import com.extantape.waycave.preview.CavePlan;
import com.extantape.waycave.preview.Census;
import com.extantape.waycave.preview.Garden;
import com.extantape.waycave.preview.Palette;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Round 8 concept palettes (concepts-v8.yml): walkways stay lit by light a player can see, at the shipped rule of 6 or
 * more, and the garden always places its path lanterns. Applies each palette the way ConceptRender does.
 */
class ConceptPaletteTest {
    static final long[] SEEDS = {20261129, 20269048, 20276967};

    @AfterEach
    void putTheGlobalsBack() { ConceptRender.reset(); }

    @SuppressWarnings("unchecked")
    static Map<String, Object> root() {
        try (InputStream in = ConceptPaletteTest.class.getResourceAsStream("/concepts-v8.yml")) {
            return (Map<String, Object>) new Yaml().load(in);
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    @SuppressWarnings("unchecked")
    static CavePlan build(long seed, Palette p, Map<String, Object> root) {
        ConceptRender.reset();
        Map<String, Object> body = (Map<String, Object>) ((Map<String, Object>) root.get("palettes")).get(p.id());
        ConceptRender.apply((Map<?, ?>) body.get("sig"));
        Garden.apply((Map<?, ?>) body.get("garden"));
        List<?> gs = (List<?>) ((Map<String, Object>) root.getOrDefault("gates", Map.of())).get(p.id());
        if (gs != null) com.extantape.waycave.preview.GateDesign.OVERRIDE = ConceptRender.gate((Map<?, ?>) gs.get(0));
        return CaveGen.generate(seed, p);
    }

    @Test
    void everyConceptPaletteReads() {
        List<String> problems = new ArrayList<>();
        Map<String, Palette> all = Palette.readAll(root(), problems);
        assertEquals(List.of(), problems);
        assertEquals(List.of("warpglow", "palebloom", "warpglow-full", "palebloom-full"), List.copyOf(all.keySet()));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> pluginRoot() {
        try (InputStream in = ConceptPaletteTest.class.getResourceAsStream("/palettes-v8-plugin.yml")) {
            return (Map<String, Object>) new Yaml().load(in);
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    static long fingerprint(CavePlan p) {
        long h = 1125899906842597L;
        for (int x = 0; x < p.w; x++) for (int y = 0; y < p.h; y++) for (int z = 0; z < p.d; z++) h = 31 * h + p.get(x, y, z).hashCode();
        return h;
    }

    /**
     * Round 8: the drop-in palettes.yml for the preview plugin (palettes-v8-plugin.yml, the shipped two plus the four round 8 looks), and /cavepreview build (PaletteStyle.use on the
     * plugin file) builds exactly the cave the renders build from concepts-v8.yml. The plain palettes stay plain.
     */
    @Test
    void thePluginBuildsEachConceptLikeTheRenders() {
        Map<String, Object> plugin = pluginRoot(), concepts = root();
        List<String> problems = new ArrayList<>();
        Map<String, Palette> all = Palette.readAll(plugin, problems);
        assertEquals(List.of(), problems);
        assertEquals(List.of("waywillow", "waymaple", "warpglow", "palebloom", "warpglow-full", "palebloom-full"), List.copyOf(all.keySet()));
        Map<String, Palette> mine = Palette.readAll(concepts, new ArrayList<>());
        for (String id : mine.keySet()) {
            long seed = SEEDS[1];
            com.extantape.waycave.preview.PaletteStyle.use(plugin, id, seed);
            assertTrue(Garden.ON, id + ": garden style not applied from the plugin file");
            long a = fingerprint(CaveGen.generate(seed, all.get(id)));
            com.extantape.waycave.preview.PaletteStyle.use(concepts, id, seed);
            long b = fingerprint(CaveGen.generate(seed, mine.get(id)));
            assertEquals(b, a, id + ": the plugin's entry has drifted from concepts-v8.yml");
        }
        // The shipped two must build exactly as the shipped palettes.yml builds them. An older copy of them in this file
        // (without their garden:) made every waywillow layout fail its walk checks on a server.
        Map<String, Object> shipped;
        try (InputStream in = com.extantape.waycave.preview.CavePreview.class.getResourceAsStream("/palettes.yml")) {
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) new Yaml().load(in);
            shipped = m;
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
        Map<String, Palette> ship = Palette.readAll(shipped, new ArrayList<>());
        for (String id : List.of("waywillow", "waymaple")) {
            long seed = SEEDS[1];
            com.extantape.waycave.preview.PaletteStyle.use(plugin, id, seed);
            assertNull(com.extantape.waycave.preview.GateDesign.OVERRIDE, id + " picked up a concept gate");
            long a = fingerprint(CaveGen.generate(seed, all.get(id)));
            com.extantape.waycave.preview.PaletteStyle.use(shipped, id, seed);
            long b = fingerprint(CaveGen.generate(seed, ship.get(id)));
            assertEquals(b, a, id + ": the plugin file's copy has drifted from the shipped palettes.yml");
        }
        com.extantape.waycave.preview.PaletteStyle.reset();
    }

    @Test
    void walkwaysAreLitByLightYouCanSee() {
        Map<String, Object> root = root();
        for (Palette p : Palette.readAll(root, new ArrayList<>()).values()) for (long seed : SEEDS) {
            CavePlan plan = build(seed, p, root);
            Census.Report r = Census.of(plan);
            assertTrue(r.visibleWalkMean() >= 6, seed + "/" + p.id() + ": walkways lit mostly by hidden light, " + r.summary());
            Object lamps = plan.facts.get("path lanterns");
            assertNotNull(lamps, seed + "/" + p.id() + ": no path lanterns recorded");
            assertTrue(((Number) lamps).intValue() >= 4, seed + "/" + p.id() + ": only " + lamps + " path lanterns");
        }
    }

    /** One plan per palette and seed, built once: the whole-plan scans below read the same three. */
    static final Map<String, CavePlan> PLANS = new java.util.LinkedHashMap<>();

    static List<CavePlan> plans() {
        if (PLANS.isEmpty()) {
            Map<String, Object> root = root();
            for (Palette p : Palette.readAll(root, new ArrayList<>()).values()) for (long seed : new long[] {SEEDS[0], 20371995})
                PLANS.put(p.id() + "/" + seed, build(seed, p, root));
            ConceptRender.reset();
        }
        return List.copyOf(PLANS.values());
    }

    interface Cell { void at(int x, int y, int z, String b, String n); }

    static void scan(CavePlan plan, Cell c) {
        for (int x = 0; x < plan.w; x++) for (int z = 0; z < plan.d; z++) for (int y = 0; y < plan.h; y++) {
            String b = plan.get(x, y, z);
            if (b.equals(CavePlan.VOID) || b.equals("minecraft:air")) continue;
            c.at(x, y, z, b, Blocks.name(b));
        }
    }

    static String where(CavePlan plan, int x, int y, int z, String b) { return plan.palette + "/" + plan.seed + " " + x + "," + y + "," + z + " " + b; }

    @Test
    void wallLightsNeverCutIntoTheSignatureTrunk() {
        // Round 8: wall nests treated a trunk against the rock as rock and set glowstone up it (Amberhive A, seed 20261129).
        for (CavePlan plan : plans()) {
            String[] at = String.valueOf(plan.facts.get("signature at")).split(",");
            int x = Integer.parseInt(at[0].trim()), z = Integer.parseInt(at[1].trim()), y = 0, run = 0;
            while (y < plan.h && !com.extantape.waycave.preview.CaveGen.woody(Blocks.name(plan.get(x, y, z)))) y++;
            while (y < plan.h && com.extantape.waycave.preview.CaveGen.woody(Blocks.name(plan.get(x, y, z)))) { run++; y++; }
            assertTrue(run >= 4, plan.palette + "/" + plan.seed + " trunk at " + x + "," + z + " is " + run + " high, then " + plan.get(x, y, z));
        }
    }

    @Test
    void leavesNeverDecay() {
        // In game, leaves more than six from a log fall apart unless they're persistent. Crowns here are shaped, not grown.
        for (CavePlan plan : plans()) {
            List<String> bad = new ArrayList<>();
            scan(plan, (x, y, z, b, n) -> { if (n.endsWith("_leaves") && !b.contains("persistent=true")) bad.add(where(plan, x, y, z, b)); });
            assertEquals(List.of(), bad.stream().limit(5).toList());
        }
    }

    @Test
    void nothingFallsWhenTheChunkLoads() {
        Set<String> gravity = Set.of("sand", "red_sand", "gravel", "suspicious_sand", "suspicious_gravel", "anvil", "dragon_egg");
        for (CavePlan plan : plans()) {
            List<String> bad = new ArrayList<>();
            scan(plan, (x, y, z, b, n) -> {
                if ((gravity.contains(n) || n.endsWith("_concrete_powder")) && Blocks.passable(plan.get(x, y - 1, z))) bad.add(where(plan, x, y, z, b));
            });
            assertEquals(List.of(), bad.stream().limit(5).toList());
        }
    }

    @Test
    void hangingThingsHangFromSomething() {
        // Vines, roots, moss, blossoms and downward dripstone break in game with nothing above them.
        for (CavePlan plan : plans()) {
            List<String> bad = new ArrayList<>();
            scan(plan, (x, y, z, b, n) -> {
                if (!Blocks.hanging(b) || n.equals("glow_lichen") || n.equals("amethyst_cluster") || n.equals("end_rod")) return;
                if (n.equals("pointed_dripstone") && b.contains("vertical_direction=up")) return;
                String up = plan.get(x, y + 1, z);
                boolean held = !Blocks.seeThrough(up) && !Blocks.passable(up) || Blocks.name(up).startsWith(n.replace("_plant", "")) || (n.equals("pointed_dripstone") && Blocks.name(up).equals(n));
                if (!held) bad.add(where(plan, x, y, z, b) + " under " + up);
            });
            assertEquals(List.of(), bad.stream().limit(5).toList());
        }
    }

    @Test
    void noNyliumShowsItsNetherrackSide() {
        for (CavePlan plan : plans()) {
            List<String> bad = new ArrayList<>();
            scan(plan, (x, y, z, b, n) -> {
                if (!n.endsWith("_nylium")) return;
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                    if (Blocks.seeThrough(plan.get(x + d[0], y, z + d[1]))) { bad.add(where(plan, x, y, z, b)); return; }
            });
            assertEquals(List.of(), bad.stream().limit(5).toList());
        }
    }

    @Test
    void plantsStandOnGroundTheyCanGrowOn() {
        // Written out here on its own, from the game's placement rules, so it checks the generator instead of copying it.
        Set<String> dirt = Set.of("grass_block", "dirt", "coarse_dirt", "podzol", "rooted_dirt", "moss_block", "pale_moss_block",
            "mud", "muddy_mangrove_roots", "mycelium");
        Set<String> nether = Set.of("warped_roots", "crimson_roots", "nether_sprouts", "warped_fungus", "crimson_fungus");
        Set<String> dry = Set.of("short_dry_grass", "tall_dry_grass", "dead_bush");
        Set<String> flowers = Set.of("short_grass", "tall_grass", "fern", "large_fern", "dandelion", "poppy", "blue_orchid", "allium",
            "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley",
            "wildflowers", "pink_petals", "sweet_berry_bush", "bush", "firefly_bush", "torchflower", "sunflower", "lilac", "rose_bush", "peony",
            "azalea", "flowering_azalea", "open_eyeblossom", "closed_eyeblossom");
        for (CavePlan plan : plans()) {
            List<String> bad = new ArrayList<>();
            scan(plan, (x, y, z, b, n) -> {
                if (b.contains("half=upper")) return;
                String under = Blocks.name(plan.get(x, y - 1, z));
                boolean ok;
                if (nether.contains(n)) ok = dirt.contains(under) || under.endsWith("_nylium") || under.equals("soul_soil");
                else if (dry.contains(n)) ok = dirt.contains(under) || under.endsWith("sand") || under.endsWith("terracotta");
                else if (flowers.contains(n)) ok = dirt.contains(under) || (n.contains("azalea") && under.equals("clay"));
                else return;
                if (!ok) bad.add(where(plan, x, y, z, b) + " on " + under);
            });
            assertEquals(List.of(), bad.stream().limit(5).toList());
        }
    }

    @Test
    void theApronShowsTheWorldNumberInBars() {
        for (CavePlan plan : plans()) {
            int world = ((Number) plan.facts.get("gate world")).intValue(), gx = plan.gate[0], f = plan.gate[1] - 1, gz = plan.gate[2];
            int bars = 0;
            for (int a = -3; a <= 3; a++) {
                boolean bar = false;
                for (int d = 1; d <= 5; d++) if (Blocks.name(plan.get(gx + a, f, gz + d)).endsWith("_concrete")) bar = true;
                if (bar) bars++;
            }
            assertEquals(world, bars, plan.palette + "/" + plan.seed + ": the apron shows " + bars + " bars for world " + world);
        }
    }

    @Test
    void theMapMarksEveryPlaceAndTheSignatureHasNoDrops() {
        for (CavePlan plan : plans()) {
            assertTrue(((Number) plan.facts.get("map marks")).intValue() >= 4, plan.palette + "/" + plan.seed + ": map marks " + plan.facts.get("map marks"));
            Checks.Result r = Checks.reach(Checks.of(plan), plan.spawn, true, 1, plan.h - 2);
            assertEquals(List.of(), r.drops().stream().limit(5).toList(), plan.palette + "/" + plan.seed);
            Checks.Result walk = Checks.reach(Checks.of(plan), plan.spawn, false, 1, plan.h - 2);
            for (var t : plan.targets.entrySet()) {
                int[] v = t.getValue();
                boolean reached = false;
                for (int dx = -2; dx <= 2 && !reached; dx++) for (int dz = -2; dz <= 2 && !reached; dz++) for (int dy = -1; dy <= 1 && !reached; dy++)
                    if (walk.reaches(v[0] + dx, v[1] + dy, v[2] + dz)) reached = true;
                assertTrue(reached, plan.palette + "/" + plan.seed + ": " + t.getKey() + " can't be reached on foot without jumping");
            }
        }
    }

    @Test
    void glowSpritesFloatInOpenAirAndAreCounted() {
        for (CavePlan plan : plans()) {
            int inside = 0;
            for (double[] s : plan.sprites) if (!Blocks.passable(plan.get((int) Math.floor(s[0]), (int) Math.floor(s[1]), (int) Math.floor(s[2])))) inside++;
            assertEquals(0, inside, plan.palette + "/" + plan.seed + ": sprites inside blocks");
            System.out.println("sprites " + plan.palette + "/" + plan.seed + " " + plan.sprites.size());
        }
    }

    /**
     * The game refuses a block with a property it doesn't have, and the first server build of Wartwood B stopped on
     * mushroom_stem[axis=y]. Every upright trunk in every look, on the preview's seeds, names an axis only where the
     * block has one.
     */
    @Test
    void trunksNameAnAxisOnlyWhereTheBlockHasOne() {
        Map<String, Object> plugin = pluginRoot();
        Map<String, Palette> all = Palette.readAll(plugin, new ArrayList<>());
        for (String id : List.of("warpglow", "palebloom", "warpglow-full", "palebloom-full")) for (long seed : new long[] {20261129L, 20348238L}) {
            com.extantape.waycave.preview.PaletteStyle.use(plugin, id, seed);
            for (String k : CaveGen.generate(seed, all.get(id)).kinds()) {
                if (!k.contains("axis=")) continue;
                assertTrue(CaveGen.hasAxis(k), id + "/" + seed + ": " + k + " names an axis the block doesn't have");
            }
        }
        com.extantape.waycave.preview.PaletteStyle.reset();
        assertEquals("minecraft:mushroom_stem", CaveGen.upright("mushroom_stem"));
        assertEquals("minecraft:mangrove_wood[axis=y]", CaveGen.upright("mangrove_wood"));
        assertEquals("minecraft:warped_stem[axis=y]", CaveGen.upright("minecraft:warped_stem"));
    }
}
