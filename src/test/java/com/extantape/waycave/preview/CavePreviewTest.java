package com.extantape.waycave.preview;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** The preview cave's promises, over several seeds and every shipped palette. */
class CavePreviewTest {
    static final long[] SEEDS = {1, 2, 3, 42, 777, -9001};

    @SuppressWarnings("unchecked")
    static Map<String, Palette> palettes(List<String> problems) {
        try (InputStream in = CavePreviewTest.class.getResourceAsStream("/palettes.yml")) {
            return Palette.readAll((Map<String, Object>) new Yaml().load(in), problems);
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    static Palette first() { return palettes(new ArrayList<>()).values().iterator().next(); }

    static final Map<String, CavePlan> CACHE = new HashMap<>();

    static CavePlan plan(long seed, Palette p) { return CACHE.computeIfAbsent(seed + "/" + p.id(), k -> CaveGen.generate(seed, p)); }

    @Test
    void theShippedPalettesAreAllValidAndThereAreAtLeastFive() {
        List<String> problems = new ArrayList<>();
        Map<String, Palette> all = palettes(problems);
        assertEquals(List.of(), problems);
        assertTrue(all.size() >= 5, "palettes: " + all.keySet());
    }

    @Test
    void aPaletteWithAnUnsafeBlockIsRefusedWhole() {
        for (String bad : List.of("sand", "gravel", "netherrack", "magma_block", "diamond_block", "iron_ore", "spawner", "chest", "lava", "budding_amethyst")) {
            Map<String, Object> body = new HashMap<>(Map.of("label", "Bad", "strata", List.of("stone", bad), "floor", Map.of("stone", 1),
                "column", List.of("stone"), "landmark", List.of("stone"), "lip", "tuff_wall"));
            List<String> problems = new ArrayList<>();
            Map<String, Palette> got = Palette.readAll(Map.of("palettes", Map.of("bad", body)), problems);
            assertTrue(got.isEmpty(), bad + " was let through");
            assertTrue(problems.stream().anyMatch(s -> s.contains(bad)), problems.toString());
        }
        List<String> problems = new ArrayList<>();
        Map<String, Object> notWall = Map.of("strata", List.of("stone"), "floor", Map.of("stone", 1), "column", List.of("stone"),
            "landmark", List.of("stone"), "lip", "stone");
        assertTrue(Palette.readAll(Map.of("palettes", Map.of("p", notWall)), problems).isEmpty());
    }

    @Test
    void everyPlaceThatMattersIsReachableOnFoot() {
        for (Palette p : palettes(new ArrayList<>()).values()) for (long seed : SEEDS) {
            CavePlan plan = plan(seed, p);
            Checks.Result r = Checks.reach(Checks.of(plan), plan.spawn, false, 1, plan.h - 2);
            for (var t : plan.targets.entrySet())
                assertTrue(r.reaches(t.getValue()[0], t.getValue()[1], t.getValue()[2]), seed + "/" + p.id() + ": can't walk to " + t.getKey());
        }
    }

    @Test
    void withoutAccessTheRockfallIsADeadEndAndTheSecondChamberCantBeReached() {
        for (long seed : SEEDS) {
            CavePlan plan = plan(seed, first());
            Checks.Result r = Checks.reach(Checks.withRockfall(plan), plan.spawn, true, 1, plan.h - 2);
            for (Checks.Stand s : r.reached().values()) assertFalse(plan.isProtected(s.x(), s.fy(), s.z()), seed + ": reached the protected side at " + s);
            int[] mouth = plan.targets.get("passage mouth");
            assertTrue(r.reaches(mouth[0], mouth[1], mouth[2]), "the shared part of the passage stays open");
            int[] niche = plan.niche.get(0);
            assertTrue(r.reaches(niche[0], mouth[1], niche[1]), "the niche itself can be walked into");
            assertFalse(plan.rockfall.isEmpty());
            assertTrue(plan.rockfall.stream().allMatch(c -> c[0] >= plan.protectedFromX));
        }
    }

    @Test
    void noDropsOfTwoOrMoreAndNoTraps() {
        for (Palette p : palettes(new ArrayList<>()).values()) for (long seed : SEEDS) {
            CavePlan plan = plan(seed, p);
            Checks.Result r = Checks.reach(Checks.of(plan), plan.spawn, true, 1, plan.h - 2);
            assertEquals(List.of(), r.drops().stream().limit(5).toList(), seed + "/" + p.id());
            assertEquals(List.of(), Checks.hazards(Checks.of(plan), 0, 0, 0, plan.w - 1, plan.h - 1, plan.d - 1), seed + "/" + p.id());
        }
    }

    @Test
    void everyWalkableSpotHasLightNineOrMore() {
        for (Palette p : palettes(new ArrayList<>()).values()) for (long seed : SEEDS) {
            CavePlan plan = plan(seed, p);
            Light l = Light.of(plan);
            Checks.Result r = Checks.reach(Checks.of(plan), plan.spawn, true, 1, plan.h - 2);
            assertEquals(List.of(), Checks.dark(Checks.of(plan), r, c -> l.get(c[0], c[1], c[2]), 9).stream().limit(5).toList(), seed + "/" + p.id());
        }
    }

    @Test
    void gatesAndLabelsHaveClearZones() {
        for (Palette p : palettes(new ArrayList<>()).values()) for (long seed : SEEDS) {
            CavePlan plan = plan(seed, p);
            assertEquals(List.of(), Checks.zoneProblems(Checks.of(plan), plan.clearZones).stream().limit(5).toList(), seed + "/" + p.id());
        }
    }

    @Test
    void nothingIsLowAndTheCavernIsTall() {
        for (Palette p : palettes(new ArrayList<>()).values()) for (long seed : SEEDS) {
            CavePlan plan = plan(seed, p);
            int peak = ((Number) plan.facts.get("peak above lowest floor")).intValue();
            assertTrue(peak >= 44 && peak <= 62, seed + "/" + p.id() + ": peak " + peak);
            Checks.Result r = Checks.reach(Checks.of(plan), plan.spawn, false, 1, plan.h - 2);
            int[] g = plan.gate;
            for (Checks.Stand s : r.reached().values()) {
                if (Math.abs(s.x() - g[0]) <= 3 && Math.abs(s.z() - g[2]) <= 1) continue; // under the gate's own arch
                for (int y = s.fy(); y < s.fy() + 6; y++)
                    assertTrue(Blocks.passable(plan.get(s.x(), y, s.z())), seed + "/" + p.id() + ": less than six open blocks over " + s + ", " + plan.get(s.x(), y, s.z()));
            }
        }
    }

    @Test
    void theSameSeedRebuildsIdenticallyAndTwoSeedsDiffer() {
        Palette p = first();
        CavePlan a = CaveGen.generate(42, p), b = CaveGen.generate(42, p), c = CaveGen.generate(43, p);
        assertEquals(fingerprint(a), fingerprint(b));
        Set<Long> openA = open(a), openC = open(c);
        long both = openA.stream().filter(openC::contains).count();
        double jaccard = both / (double) (openA.size() + openC.size() - both);
        assertTrue(jaccard < 0.75, "two seeds share " + jaccard + " of their open space");
        assertNotEquals(a.facts, c.facts);
    }

    @Test
    void theSameSeedInAnotherPaletteKeepsTheShapeButChangesTheRock() {
        var all = new ArrayList<>(palettes(new ArrayList<>()).values());
        CavePlan a = plan(7, all.get(0)), b = plan(7, all.get(1));
        for (String k : List.of("radius", "peak above lowest floor", "landmark", "landmark at"))
            assertEquals(a.facts.get(k), b.facts.get(k), "shape is the seed's: " + k);
        assertNotEquals(a.kinds(), b.kinds());
    }

    @Test
    void gateSignaturesAreUniquePerWorldAndBothEndsMatch() {
        List<String> worlds = List.of("a_survival", "a_creative", "b_survival", "b_flat", "c_survival", "c_magic");
        Map<String, GateDesign.Signature> s = GateDesign.deal(5, worlds);
        assertEquals(worlds.size(), s.values().stream().map(x -> x.main()).distinct().count(), "main stones repeat: " + s);
        assertEquals(GateDesign.deal(5, worlds), s, "dealt the same way every time");
        GateDesign.Blueprint one = GateDesign.build(s.get("a_survival")), two = GateDesign.build(GateDesign.deal(5, worlds).get("a_survival"));
        assertEquals(one.byCell(), two.byCell());
        assertEquals(one.glass(), two.glass());
        assertNotEquals(one.byCell(), GateDesign.build(s.get("b_survival")).byCell());
    }

    @Test
    void theGateIsThreeLayersDeepAndItsOpeningCanBeWalked() {
        GateDesign.Blueprint bp = GateDesign.build(GateDesign.deal(1, List.of("meadow")).get("meadow"));
        assertEquals(Set.of(-1, 0, 1), bp.parts().stream().map(GateDesign.Part::d).collect(java.util.stream.Collectors.toSet()));
        assertTrue(bp.parts().size() >= 50, "parts: " + bp.parts().size());
        for (GateDesign.Part p : bp.parts())
            if (GateDesign.inOpening(p.a(), p.v(), p.d())) assertTrue((p.v() == 0 && p.data().contains("_slab")) || Blocks.passable(p.data()), "blocks the opening: " + p);
        for (GateDesign.Part p : bp.parts()) {
            assertFalse(p.data().contains("nether_portal") || p.data().contains("end_portal") || p.data().contains("obsidian"));
            assertTrue(p.a() >= GateDesign.A0 && p.a() <= GateDesign.A1 && p.v() >= GateDesign.V0 && p.v() <= GateDesign.V1);
        }
    }

    @Test
    void theGalleryShowsEveryPaletteWithASign() {
        var all = palettes(new ArrayList<>());
        CavePlan g = Gallery.generate(3, new ArrayList<>(all.values()));
        for (Palette p : all.values()) assertTrue(g.labels.stream().anyMatch(l -> l.text().contains(p.label())), p.id());
        Checks.Result r = Checks.reach(Checks.of(g), g.spawn, true, 1, g.h - 2);
        assertEquals(List.of(), r.drops().stream().limit(5).toList());
        Light l = Light.of(g);
        assertEquals(List.of(), Checks.dark(Checks.of(g), r, c -> l.get(c[0], c[1], c[2]), 9).stream().limit(5).toList());
        assertEquals(List.of(), Checks.zoneProblems(Checks.of(g), g.clearZones).stream().limit(5).toList());
    }

    static Set<Long> open(CavePlan p) {
        Set<Long> out = new java.util.HashSet<>();
        for (int x = 0; x < p.w; x++) for (int y = 0; y < p.h; y++) for (int z = 0; z < p.d; z++)
            if (Blocks.passable(p.get(x, y, z))) out.add(Checks.key(x, y, z));
        return out;
    }

    static long fingerprint(CavePlan p) {
        long h = 1;
        for (int x = 0; x < p.w; x++) for (int y = 0; y < p.h; y++) for (int z = 0; z < p.d; z++) h = h * 31 + p.get(x, y, z).hashCode();
        return h;
    }
}
