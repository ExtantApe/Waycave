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
    static final int WIDTH = 3, HEIGHT = 4;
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

    /** 31 gates in eight made-up groups, as many gates as the live cave keeps. */
    static List<GateSites.Want> thirtyOne() {
        int[] sizes = {6, 5, 5, 4, 4, 3, 2, 2};
        List<GateSites.Want> out = new ArrayList<>();
        for (int g = 0; g < sizes.length; g++) for (int i = 0; i < sizes[g]; i++) out.add(new GateSites.Want("station-g" + g + "w" + i, "group" + g));
        return out;
    }

    @Test
    void everyGateGetsASafePlaceOrNoneDoes() {
        List<String> census = new ArrayList<>();
        for (String look : Preflight.SHIPPED_LOOKS.stream().sorted().toList()) for (long seed : SEEDS) {
            CavePlan p = plan(look, seed);
            GateSites.Result r = GateSites.find(p, thirtyOne(), WIDTH, HEIGHT);
            census.add(look + "/" + seed + ": " + (r.ok() ? "31 placed" : "refused: " + r.refusals()));
            if (!r.ok()) {
                assertEquals(List.of(), r.sites(), "a refusal places no gate");
                continue;
            }
            assertEquals(31, r.sites().size());
            Set<String> ids = new HashSet<>(), cells = new HashSet<>();
            for (GateSites.Site s : r.sites()) {
                assertTrue(ids.add(s.id()), "one place per gate");
                for (int[] c : GateSites.plane(s, WIDTH)) assertTrue(cells.add(c[0] + "," + s.y() + "," + c[1]), look + "/" + seed + ": two gates share a block");
                double dx = s.x() - p.spawn[0], dz = s.z() - p.spawn[2];
                assertTrue(Math.sqrt(dx * dx + dz * dz) >= GateSites.SPAWN_CLEAR - WIDTH, look + "/" + seed + ": a gate too near the spawn");
            }
            assertEquals(List.of(), SwapCheck.gates(p, Checks.of(p), r.sites(), WIDTH, HEIGHT), look + "/" + seed + ": the places fail their own check");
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
