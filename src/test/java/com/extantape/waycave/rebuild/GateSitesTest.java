package com.extantape.waycave.rebuild;

import static org.junit.jupiter.api.Assertions.*;

import com.extantape.waycave.preview.CaveGen;
import com.extantape.waycave.preview.CavePlan;
import com.extantape.waycave.preview.Checks;
import com.extantape.waycave.preview.Palette;
import com.extantape.waycave.preview.PaletteStyle;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Gate places in seeded caves, over all six shipped looks: either every gate gets a safe place or none does, and a
 * place that stops being open floor after the swap fails the check that would put the old cave back.
 */
class GateSitesTest {
    /** The gate size the plugin plans for: the largest over every look in the shipped config.yml (fargate is 3 by 5). */
    static final int[] SIZE = shippedGateSize();
    static final int WIDTH = SIZE[0], HEIGHT = SIZE[1];
    static final long[] SEEDS = {20261129L, 20348238L};
    static final Map<String, CavePlan> PLANS = new LinkedHashMap<>();

    @AfterEach
    void plain() { PaletteStyle.reset(); }

    @SuppressWarnings("unchecked")
    static Map<String, Object> root() {
        try (InputStream in = GateSitesTest.class.getResourceAsStream("/palettes.yml")) {
            return (Map<String, Object>) new Yaml().load(in);
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    static CavePlan plan(String look, long seed) {
        return PLANS.computeIfAbsent(look + "/" + seed, k -> {
            Map<String, Object> root = root();
            Map<String, Palette> all = Palette.readAll(root, new ArrayList<>());
            PaletteStyle.use(root, look, seed);
            try { return CaveGen.generate(seed, all.get(look)); } finally { PaletteStyle.reset(); }
        });
    }

    @SuppressWarnings("unchecked")
    static int[] shippedGateSize() {
        try (InputStream in = GateSitesTest.class.getResourceAsStream("/config.yml")) {
            Map<String, Object> looks = (Map<String, Object>) ((Map<String, Object>) new Yaml().load(in)).get("looks");
            int w = 1, h = 2; // the plugin's own floor, as CaveRebuild.gateSize starts
            for (Object v : looks.values()) {
                Map<String, Object> look = (Map<String, Object>) v;
                w = Math.max(w, ((Number) look.getOrDefault("width", 3)).intValue());
                h = Math.max(h, ((Number) look.getOrDefault("height", 4)).intValue());
            }
            return new int[] {w, h};
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    /**
     * 31 gates, as many as a large cave keeps, split into groups three ways: eight uneven groups, one group holding all
     * of them, and every gate in a group of its own. The real group sizes stay off the repo; these bracket them.
     */
    static final int[][] GROUPINGS = {{6, 5, 5, 4, 4, 3, 2, 2}, {31}, ones(31)};

    static int[] ones(int n) {
        int[] out = new int[n];
        java.util.Arrays.fill(out, 1);
        return out;
    }

    static List<GateSites.Want> thirtyOne() { return thirtyOne(GROUPINGS[0]); }

    static List<GateSites.Want> thirtyOne(int[] sizes) {
        List<GateSites.Want> out = new ArrayList<>();
        for (int g = 0; g < sizes.length; g++) for (int i = 0; i < sizes[g]; i++) out.add(new GateSites.Want("station-g" + g + "w" + i, "group" + g));
        return out;
    }

    @Test
    void theSizeIsTheLargestShippedLook() {
        assertArrayEquals(new int[] {3, 5}, SIZE, "the shipped looks are default 3x4 and fargate 3x5");
    }

    @Test
    void everyShippedLookPlacesAll31GatesSafely() {
        List<String> census = new ArrayList<>();
        for (String look : Preflight.SHIPPED_LOOKS.stream().sorted().toList()) for (long seed : SEEDS) for (int[] grouping : GROUPINGS) {
            CavePlan p = plan(look, seed);
            String name = look + "/" + seed + " in " + grouping.length + " groups at " + WIDTH + "x" + HEIGHT;
            GateSites.Result r = GateSites.find(p, thirtyOne(grouping), WIDTH, HEIGHT);
            census.add(name + ": " + (r.ok() ? "31 placed" : "refused: " + r.refusals()));
            assertTrue(r.ok(), name + " should place all 31 gates: " + r.refusals());
            assertEquals(31, r.sites().size());
            Set<String> ids = new HashSet<>(), cells = new HashSet<>();
            for (GateSites.Site s : r.sites()) {
                assertTrue(ids.add(s.id()), "one place per gate");
                for (int[] c : GateSites.plane(s, WIDTH)) assertTrue(cells.add(c[0] + "," + s.y() + "," + c[1]), name + ": two gates share a block");
                double dx = s.x() - p.spawn[0], dz = s.z() - p.spawn[2];
                assertTrue(Math.sqrt(dx * dx + dz * dz) >= GateSites.SPAWN_CLEAR - WIDTH, name + ": a gate too near the spawn");
            }
            assertEquals(List.of(), SwapCheck.gates(p, Checks.of(p), r.sites(), WIDTH, HEIGHT), name + ": the places fail their own check");
        }
        System.out.println("Gate places in seeded caves:\n  " + String.join("\n  ", census));
    }

    @Test
    void refusesWhenThereIsNoRoomForEveryGate() {
        CavePlan p = plan("waywillow", SEEDS[0]);
        List<GateSites.Want> many = new ArrayList<>();
        for (int i = 0; i < 2000; i++) many.add(new GateSites.Want("w" + i, "g" + (i % 10)));
        GateSites.Result r = GateSites.find(p, many, WIDTH, HEIGHT);
        assertFalse(r.ok());
        assertEquals(List.of(), r.sites());
        assertTrue(r.refusals().get(0).contains("No safe place"), r.refusals().toString());
    }

    @Test
    void refusesTwoGatesWithOneIdAndAnImpossibleSize() {
        CavePlan p = plan("waywillow", SEEDS[0]);
        GateSites.Result twice = GateSites.find(p, List.of(new GateSites.Want("a", "g"), new GateSites.Want("a", "g")), WIDTH, HEIGHT);
        assertFalse(twice.ok());
        assertTrue(twice.refusals().get(0).contains("same id"));
        assertFalse(GateSites.find(p, List.of(new GateSites.Want("a", "g")), 0, HEIGHT).ok());
        assertFalse(GateSites.find(p, List.of(new GateSites.Want("a", "g")), WIDTH, 1).ok());
    }

    @Test
    void refusesALayoutWithNoSpawn() {
        CavePlan p = new CavePlan(10, 10, 10, 1, "waywillow");
        GateSites.Result r = GateSites.find(p, List.of(new GateSites.Want("a", "g")), WIDTH, HEIGHT);
        assertFalse(r.ok());
        assertEquals(List.of(), r.sites());
    }

    @Test
    void theCheckAfterASwapRefusesAGateWhoseFloorIsBlocked() {
        CavePlan p = plan("waymaple", SEEDS[0]);
        GateSites.Result r = GateSites.find(p, List.of(new GateSites.Want("a", "g"), new GateSites.Want("b", "g")), WIDTH, HEIGHT);
        assertTrue(r.ok(), r.refusals().toString());
        GateSites.Site s = r.sites().get(0);
        Set<String> filled = new HashSet<>();
        for (int[] c : GateSites.plane(s, WIDTH)) for (int y = s.y(); y < s.y() + HEIGHT; y++) filled.add(c[0] + "," + y + "," + c[1]);
        Checks.Grid built = (x, y, z) -> filled.contains(x + "," + y + "," + z) ? "minecraft:stone" : p.solidOrSelf(x, y, z);
        List<String> out = SwapCheck.gates(p, built, r.sites(), WIDTH, HEIGHT);
        assertFalse(out.isEmpty());
        assertTrue(out.stream().anyMatch(l -> l.startsWith("a's gate place")), out.toString());
    }

    @Test
    void theBlockCheckNamesWhatDiffers() {
        Snapshot.Reader plan = (x, y, z) -> y < 2 ? "minecraft:stone" : "minecraft:air";
        assertEquals(List.of(), SwapCheck.blocks(0, 0, 0, 4, 4, 4, plan, plan));
        Snapshot.Reader built = (x, y, z) -> x == 1 && y == 3 && z == 2 ? "minecraft:dirt" : plan.get(x, y, z);
        List<String> out = SwapCheck.blocks(0, 0, 0, 4, 4, 4, plan, built);
        assertEquals(1, out.size());
        assertTrue(out.get(0).startsWith("1 blocks") && out.get(0).contains("1 3 2 is minecraft:dirt"), out.get(0));
        Snapshot.Reader unknown = (x, y, z) -> null;
        assertFalse(SwapCheck.blocks(0, 0, 0, 2, 2, 2, unknown, plan).isEmpty(), "a block the plan can't name is a difference");
    }
}
