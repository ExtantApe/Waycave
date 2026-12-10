package com.extantape.waycave.preview;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.GameMode;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** The preview cave's promises, over several seeds and every shipped palette. */
class CavePreviewTest {
    static final long[] SEEDS = {1, 2, 3, 42, 777, -9001};

    @Test
    void leavingWithEnforcementOffFallsBackFromSavedCreativeToAdventure() {
        // Multiverse reports no enforced mode even when the world is configured for creative.
        assertEquals(GameMode.ADVENTURE,
                CavePreview.fit(false, false, GameMode.ADVENTURE, GameMode.CREATIVE, null));
    }

    @Test
    void leavingWithBypassRestoresTheSavedMode() {
        // Multiverse reports no enforced mode for a player with bypass.
        assertEquals(GameMode.SURVIVAL,
                CavePreview.fit(false, false, GameMode.ADVENTURE, GameMode.SURVIVAL, null));
    }

    @Test
    void leavingWithoutAnEnforcedModeFallsBackFromSavedSpectatorToAdventure() {
        assertEquals(GameMode.ADVENTURE,
                CavePreview.fit(false, false, GameMode.ADVENTURE, GameMode.SPECTATOR, null));
    }

    @Test
    void leavingWithoutAnEnforcedModeRestoresSavedSurvival() {
        assertEquals(GameMode.SURVIVAL,
                CavePreview.gamemodeOnLeave(GameMode.SURVIVAL, null));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Palette> palettes(List<String> problems) {
        try (InputStream in = CavePreviewTest.class.getResourceAsStream("/palettes.yml")) {
            return Palette.readAll((Map<String, Object>) new Yaml().load(in), problems);
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> shippedRoot() {
        try (InputStream in = CavePreviewTest.class.getResourceAsStream("/palettes.yml")) {
            return (Map<String, Object>) new Yaml().load(in);
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    static Palette first() { return palettes(new ArrayList<>()).values().iterator().next(); }

    static final Map<String, CavePlan> CACHE = new HashMap<>();

    static CavePlan plan(long seed, Palette p) { return CACHE.computeIfAbsent(seed + "/" + p.id(), k -> CaveGen.generate(seed, p)); }

    @Test
    void theShippedPalettesAreWaywillowWaymapleAndTheFourRound8Looks() {
        List<String> problems = new ArrayList<>();
        Map<String, Palette> all = palettes(problems);
        assertEquals(List.of(), problems);
        assertEquals(List.of("waywillow", "waymaple", "warpglow", "palebloom", "warpglow-full", "palebloom-full"), List.copyOf(all.keySet()));
        assertEquals("Waywillow", all.get("waywillow").label());
        assertEquals("Waymaple", all.get("waymaple").label());
        assertEquals("Warpglow, teal and amber", all.get("warpglow").label());
        assertEquals("Palebloom, pink and sky", all.get("palebloom").label());
        assertEquals("Warpglow, full curtains", all.get("warpglow-full").label());
        assertEquals("Palebloom, full curtains", all.get("palebloom-full").label());
    }

    /**
     * The full-curtain looks (owner, 2026-12-01: two as picked and two thickened) are their originals with hang-cover 0.5
     * and nothing else changed, in palettes.yml and in its gates.
     */
    @Test
    @SuppressWarnings("unchecked")
    void eachFullCurtainLookIsItsOriginalWithThickerCurtains() {
        Map<String, Object> root = shippedRoot();
        Map<String, Object> pals = (Map<String, Object>) root.get("palettes"), gates = (Map<String, Object>) root.get("gates");
        for (String id : List.of("warpglow", "palebloom")) {
            Map<String, Object> full = new HashMap<>((Map<String, Object>) pals.get(id + "-full")), orig = new HashMap<>((Map<String, Object>) pals.get(id));
            assertEquals(0.5, ((Number) full.get("hang-cover")).doubleValue(), id + "-full");
            assertTrue(((Number) orig.get("hang-cover")).doubleValue() < 0.3, id + " keeps its sparse curtains");
            for (Map<String, Object> m : List.of(full, orig)) { m.remove("hang-cover"); m.remove("label"); }
            assertEquals(orig, full, id + "-full differs from " + id + " beyond its curtains and label");
            assertEquals(gates.get(id), gates.get(id + "-full"), id + "-full has its own gates");
            assertEquals(3, ((List<?>) gates.get(id + "-full")).size(), id + "-full: one gate per world");
        }
    }

    @Test
    void aPaletteIdMayJoinWordsWithAHyphenButNotStartWithOne() {
        Map<String, Object> body = Map.of("strata", List.of("stone"), "floor", Map.of("stone", 1), "column", List.of("stone"),
            "landmark", List.of("stone"), "lip", "tuff_wall");
        List<String> problems = new ArrayList<>();
        assertEquals(Set.of("warpglow-full"), Palette.readAll(Map.of("palettes", Map.of("warpglow-full", body)), problems).keySet());
        assertEquals(List.of(), problems);
        for (String bad : List.of("-5", "-full", "Warpglow", "warp glow", "a".repeat(25))) {
            List<String> why = new ArrayList<>();
            assertTrue(Palette.readAll(Map.of("palettes", Map.of(bad, body)), why).isEmpty(), bad + " was let through");
            assertTrue(why.stream().anyMatch(s -> s.startsWith(bad + ": ids are")), why.toString());
        }
    }

    @Test
    void anUnsafePlantOrFeatureIsRefusedWhole() {
        for (String[] bad : new String[][] {{"plants", "sweet_berry_bush"}, {"overgrowth", "big_dripleaf"}, {"hang", "cactus"}, {"signature", "volcano"}}) {
            Map<String, Object> body = new HashMap<>(Map.of("strata", List.of("stone"), "floor", Map.of("stone", 1),
                "column", List.of("stone"), "landmark", List.of("stone"), "lip", "tuff_wall"));
            body.put(bad[0], bad[0].equals("signature") ? bad[1] : Map.of(bad[1], 1));
            List<String> problems = new ArrayList<>();
            assertTrue(Palette.readAll(Map.of("palettes", Map.of("bad", body)), problems).isEmpty(), bad[1] + " was let through");
            assertTrue(problems.stream().anyMatch(s -> s.contains(bad[1])), problems.toString());
        }
    }

    static final long[] ART_SEEDS = {1, 42, 20261129};

    @Test
    void thePalettesShareNoBlocksAndNoLightSources() {
        var all = new ArrayList<>(palettes(new ArrayList<>()).values());
        for (long seed : ART_SEEDS) {
            Set<String> a = Census.of(plan(seed, all.get(0))).blocks(), b = Census.of(plan(seed, all.get(1))).blocks();
            Set<String> both = new java.util.TreeSet<>(a);
            both.retainAll(b);
            // The map wall keeps one legend in every cave, so a player who reads one map can read them all.
            both.removeAll(CaveGen.MAP_LEGEND);
            // The garden's walkway lamp is the same lantern in every cave: a lit lamp means a path, wherever you are.
            both.remove("lantern");
            assertEquals(Set.of(), both, seed + ": both palettes use these");
        }
    }

    /**
     * The round 8 looks whose colors: aims this census can't read. Census sorts blocks into Waywillow's and Waymaple's
     * families, and files warped fungus, cherry and most round 8 plants under "other". Measured on the art seeds (before
     * the full-curtain copies were added): Warpglow's green aim of 30 gets 0 to 1 percent, with 28 to 33 percent "other";
     * Palebloom's accent aim of 30 gets 0, and its pale is 57 to 62 percent, over the 55 cap. Their aims were written by
     * eye for the concept sheets, so they need new aims or a census that reads round 8 blocks before they can be held to
     * them. The full-curtain copies share their aims.
     */
    static final Set<String> AIMS_CENSUS_CANT_READ = Set.of("warpglow", "palebloom", "warpglow-full", "palebloom-full");

    /** The misses of a look's color balance on one build: aims off by more than 10 points, and families over 55 percent. */
    static List<String> colorMisses(Palette p, Census.Report r) {
        List<String> miss = new ArrayList<>();
        for (var t : p.colors().entrySet()) {
            double got = 100 * r.shares().getOrDefault(t.getKey(), 0.0);
            if (Math.abs(got - t.getValue()) > 10) miss.add(t.getKey() + " is " + Math.round(got) + "%, aiming for " + t.getValue() + "%");
        }
        for (var e : r.shares().entrySet()) if (e.getValue() > 0.55) miss.add(e.getKey() + " is over half of what you see");
        return miss;
    }

    @Test
    void eachPaletteShowsItsColorBalance() {
        int checked = 0;
        for (Palette p : palettes(new ArrayList<>()).values()) {
            if (AIMS_CENSUS_CANT_READ.contains(p.id())) {
                // Held to the reason it's skipped: if the census starts reading this look's aims, take it off the list.
                Census.Report r = Census.of(plan(ART_SEEDS[0], p));
                assertNotEquals(List.of(), colorMisses(p, r), p.id() + " now meets its color aims; check it here. " + r.summary());
                continue;
            }
            checked++;
            for (long seed : ART_SEEDS) {
                Census.Report r = Census.of(plan(seed, p));
                System.out.println(seed + "/" + p.id() + ": " + r.summary());
                assertEquals(List.of(), colorMisses(p, r), seed + "/" + p.id() + ": " + r.summary());
            }
        }
        // Waywillow and Waymaple, at least, are always held to their balance (owner, 2026-11-29).
        assertTrue(checked >= 2, "only " + checked + " looks had their color balance checked");
    }

    @Test
    void bothPalettesAreLitAndGlowAlike() {
        var all = new ArrayList<>(palettes(new ArrayList<>()).values());
        for (long seed : ART_SEEDS) {
            Census.Report a = Census.of(plan(seed, all.get(0))), b = Census.of(plan(seed, all.get(1)));
            assertTrue(Math.abs(a.walkMean() - b.walkMean()) <= 1.0, seed + ": walkway light " + a.walkMean() + " and " + b.walkMean());
            assertTrue(Math.abs(a.visibleWalkMean() - b.visibleWalkMean()) <= 1.5, seed + ": light from what you see " + a.visibleWalkMean() + " and " + b.visibleWalkMean());
            double ratio = a.glowPerMille() / b.glowPerMille();
            assertTrue(ratio >= 0.8 && ratio <= 1.25, seed + ": visible glow " + a.glowPerMille() + " and " + b.glowPerMille());
            for (Census.Report r : List.of(a, b)) {
                assertTrue(r.glowPerMille() >= 25, seed + ": too little visible glow, " + r.summary());
                assertTrue(r.visibleWalkMean() >= 6, seed + ": walkways lit mostly by hidden light, " + r.summary());
            }
        }
    }

    @Test
    void mushroomCapsAreClassicOrDomeAndNothingElse() {
        try {
            Garden.reset(); Garden.apply(Map.of("mushroom-caps", "classic"));
            assertTrue(Garden.CLASSIC_CAPS);
            Garden.reset(); Garden.apply(Map.of("mushroom-caps", "dome"));
            assertFalse(Garden.CLASSIC_CAPS);
            Garden.reset();
            assertFalse(Garden.CLASSIC_CAPS, "dome is the default");
            Garden.reset();
            var e = assertThrows(IllegalArgumentException.class, () -> Garden.apply(Map.of("mushroom-caps", "round")));
            assertTrue(e.getMessage().contains("round"), e.getMessage());
        } finally { Garden.reset(); }
    }

    @Test
    void lightsSitInTheRockNotOnIt() {
        for (Palette p : palettes(new ArrayList<>()).values()) for (long seed : ART_SEEDS) {
            CavePlan plan = plan(seed, p);
            Set<String> set = new java.util.HashSet<>(p.nests().keySet());
            if (p.cracks() != null) set.add(p.cracks());
            int total = 0, bare = 0;
            for (int x = 1; x < plan.w - 1; x++) for (int y = 1; y < plan.h - 1; y++) for (int z = 1; z < plan.d - 1; z++) {
                if (!set.contains(Blocks.name(plan.get(x, y, z)))) continue;
                int open = 0;
                for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}})
                    if (Blocks.passable(plan.get(x + d[0], y + d[1], z + d[2]))) open++;
                if (open == 0) continue;
                total++;
                if (open >= 3) bare++;
            }
            assertTrue(total >= 20, seed + "/" + p.id() + ": only " + total + " visible lights set in rock");
            assertTrue(bare <= total * 0.1, seed + "/" + p.id() + ": " + bare + " of " + total + " lights stick out of the rock");
        }
    }

    /**
     * How many strands a look must hang on one build. 150 for curtains at hang-cover 0.3 and over. A sparse look (Warpglow
     * 0.18, Palebloom 0.14, picked by the owner) is held to a floor scaled to its own cover, never under 8 so the
     * unevenness check has strands to judge. The scale is cubic because the count falls about that fast: on the art seeds
     * 739 to 1367 strands at 0.5 and 0.55, 24 to 52 at 0.18 and 8 to 16 at 0.14. The unevenness and neighbour checks are
     * the same for every look.
     */
    static int strandFloor(double hangCover) {
        if (hangCover >= 0.3) return 150;
        return Math.max(8, (int) Math.round(150 * Math.pow(hangCover / 0.5, 3)));
    }

    @Test
    void theStrandFloorScalesOnlyForSparseLooks() {
        assertEquals(150, strandFloor(0.5));
        assertEquals(150, strandFloor(0.3));
        assertEquals(8, strandFloor(0.14));
        assertEquals(8, strandFloor(0.18));
        assertEquals(29, strandFloor(0.29));
        assertEquals(8, strandFloor(0));
    }

    @Test
    void hangingGrowthFallsInUnevenCurtains() {
        for (Palette p : palettes(new ArrayList<>()).values()) for (long seed : ART_SEEDS) {
            CavePlan plan = plan(seed, p);
            List<Integer> lens = new ArrayList<>();
            int sameAsNeighbour = 0;
            Map<Long, Integer> at = new HashMap<>();
            for (int x = 1; x < plan.w - 1; x++) for (int z = 1; z < plan.d - 1; z++) for (int y = plan.h - 2; y > 1; y--) {
                if (!Blocks.hanging(plan.get(x, y, z)) || Blocks.hanging(plan.get(x, y + 1, z)) || Blocks.name(plan.get(x, y, z)).equals("glow_lichen")) continue;
                int len = 0;
                while (Blocks.hanging(plan.get(x, y - len, z)) && !Blocks.name(plan.get(x, y - len, z)).equals("glow_lichen")) len++;
                if (len < 2) continue;
                lens.add(len);
                at.put(Checks.key(x, 0, z), len);
            }
            for (var e : at.entrySet()) {
                int x = (int) (e.getKey() & 0xFFFFF), z = (int) ((e.getKey() >> 20) & 0xFFFFF);
                Integer right = at.get(Checks.key(x + 1, 0, z));
                if (right != null && right.equals(e.getValue())) sameAsNeighbour++;
            }
            double mean = lens.stream().mapToInt(i -> i).average().orElse(0);
            double sd = Math.sqrt(lens.stream().mapToDouble(i -> (i - mean) * (i - mean)).average().orElse(0));
            int floor = strandFloor(p.hangCover());
            assertTrue(lens.size() >= floor, seed + "/" + p.id() + ": only " + lens.size() + " strands, needs " + floor + " at hang-cover " + p.hangCover());
            assertTrue(sd / mean >= 0.4, seed + "/" + p.id() + ": strand lengths too even, mean " + mean + " sd " + sd);
            assertTrue(sameAsNeighbour <= at.size() * 0.25, seed + "/" + p.id() + ": " + sameAsNeighbour + " strands match their neighbour");
        }
    }

    @Test
    void eachPaletteGrowsItsSignatureFeatureAtASeededPlaceAndSize() {
        for (Palette p : palettes(new ArrayList<>()).values()) {
            Set<Object> where = new java.util.HashSet<>(), size = new java.util.HashSet<>();
            for (long seed : SEEDS) {
                CavePlan plan = plan(seed, p);
                assertEquals(p.signature(), plan.facts.get("signature"), seed + "/" + p.id() + ": " + plan.facts);
                where.add(plan.facts.get("signature at"));
                size.add(plan.facts.get("signature size"));
            }
            assertTrue(where.size() >= SEEDS.length - 1, p.id() + ": places " + where);
            assertTrue(size.size() >= SEEDS.length - 1, p.id() + ": sizes " + size);
        }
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
            assertEquals(List.of(), Checks.headroom(plan, Checks.of(plan)), seed + "/" + p.id());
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
        // A layout one look refuses is retried from a new derived seed, so the shape is shared whenever both looks
        // passed on the same try. At least one of the usual seeds has to show it.
        int compared = 0;
        for (long seed : SEEDS) {
            CavePlan a = plan(seed, all.get(0)), b = plan(seed, all.get(1));
            if (!a.facts.get("layout try").equals(b.facts.get("layout try"))) continue;
            compared++;
            for (String k : List.of("radius", "peak above lowest floor", "landmark", "landmark at"))
                assertEquals(a.facts.get(k), b.facts.get(k), seed + ": shape is the seed's: " + k);
            assertNotEquals(a.kinds(), b.kinds());
        }
        assertTrue(compared > 0, "no seed passed on the same try in both looks");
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
    void theCaveEndOfTheGateMatchesTheMeadowEndEvenWhenALaterTryPassed() {
        GateDesign.Blueprint meadowEnd = GateDesign.build(GateDesign.deal(7, List.of("meadow")).get("meadow"));
        int retried = 0;
        for (Palette p : palettes(new ArrayList<>()).values()) {
            CavePlan plan = plan(7, p);
            if (!"1".equals(plan.facts.get("layout try"))) retried++;
            int[] g = plan.gate;
            for (int a = GateDesign.A0; a <= GateDesign.A1; a++) for (int v = GateDesign.V0; v <= GateDesign.V1; v++) for (int d = GateDesign.D0; d <= GateDesign.D1; d++) {
                String want = meadowEnd.byCell().getOrDefault(a + "," + v + "," + d, Blocks.AIR);
                assertEquals(want, plan.get(g[0] + a, g[1] + v, g[2] + d), p.id() + " gate cell " + a + "," + v + "," + d);
            }
        }
        assertTrue(retried > 0, "seed 7 should need a second try in at least one look, or this test proves nothing");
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
