package com.extantape.waycave.rebuild;

import static org.junit.jupiter.api.Assertions.*;

import com.extantape.waycave.preview.CaveGen;
import com.extantape.waycave.preview.CavePlan;
import com.extantape.waycave.preview.Palette;
import com.extantape.waycave.preview.PaletteStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The live cave's passage is closed with real rock, and a layout where it can still be walked into is refused. */
class LivePlanTest {
    @AfterEach
    void plain() { PaletteStyle.reset(); }

    /** A straight tunnel along x at z 2, floor at y 1, with the hidden side from x 7. */
    static CavePlan tunnel(int... rockfallXs) {
        CavePlan p = new CavePlan(12, 7, 5, 1L, "test");
        for (int x = 0; x < 12; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 5; z++) p.set(x, y, z, "minecraft:stone");
        for (int x = 1; x <= 10; x++) for (int y = 2; y <= 4; y++) p.set(x, y, 2, "minecraft:air");
        p.spawn = new int[] {1, 2, 2};
        p.protectedFromX = 7;
        p.rockfallTop = 5;
        p.rockfallMix.add("minecraft:stone");
        for (int x : rockfallXs) p.rockfall.add(new int[] {x, 2});
        p.targets.put("front", new int[] {3, 2, 2});
        p.targets.put("behind", new int[] {9, 2, 2});
        return p;
    }

    @Test
    void aRockfallThatFillsTheTunnelSealsItAndDropsTheTargetsBehind() {
        CavePlan p = tunnel(6, 7);
        assertEquals(List.of(), LivePlan.seal(p));
        assertFalse(p.get(6, 3, 2).equals("minecraft:air"), "the rockfall is real rock now");
        assertEquals(List.of("front"), new ArrayList<>(p.targets.keySet()));
    }

    @Test
    void refusesWhenThePassageCanStillBeWalkedInto() {
        // Only the front column is listed, and its low front stays open, so the tunnel is still open.
        List<String> problems = LivePlan.seal(tunnel(7));
        assertEquals(1, problems.size());
        assertTrue(problems.getFirst().contains("can still be walked into"), problems.getFirst());
    }

    @Test
    void refusesAHiddenSideWithNoRockfallAndALayoutWithNoSpawn() {
        assertTrue(LivePlan.seal(tunnel()).getFirst().contains("no rockfall"));
        CavePlan noSpawn = tunnel(6, 7);
        noSpawn.spawn = null;
        assertTrue(LivePlan.seal(noSpawn).getFirst().contains("no spawn"));
    }

    @Test
    void aLayoutWithNoPassageNeedsNothing() {
        CavePlan p = tunnel();
        p.protectedFromX = -1;
        assertEquals(List.of(), LivePlan.seal(p));
        assertEquals(2, p.targets.size());
    }

    @Test
    void aShippedLookSealsCleanly() {
        Map<String, Object> root = GateSitesTest.root();
        Map<String, Palette> all = Palette.readAll(root, new ArrayList<>());
        PaletteStyle.use(root, "waywillow", 20261129L);
        CavePlan p;
        try { p = CaveGen.generate(20261129L, all.get("waywillow")); } finally { PaletteStyle.reset(); }
        assertTrue(p.protectedFromX >= 0, "the shipped look has a hidden passage");
        assertEquals(List.of(), LivePlan.seal(p));
        for (int[] t : p.targets.values()) assertTrue(t[0] < p.protectedFromX);
    }
}
