package com.extantape.waycave.preview;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The walk and light promises: every target a gentle walk from the spawn (steps of a half block up, one block down, no
 * jumps), nothing dark, no drops or hazards, six open blocks overhead, and visible walkway light of 6 or more. Generation
 * refuses any layout that misses one, so these also pin that the refusal works.
 */
class CertifyTest {

    /** Twenty seeds per look, beyond the six the other preview tests use, including the two that used to need a jump. */
    static final long[] WIDE = {0, 4, 5, 6, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 99, 12345, 20261129};

    static final List<String> TARGETS = List.of("spawn", "gate", "passage mouth", "welcome sign", "chamber two", "lookout", "map room");

    @Test
    void everyLookAndSeedPassesItsChecksWithEveryTargetPresent() {
        for (Palette p : CavePreviewTest.palettes(new ArrayList<>()).values()) for (long seed : WIDE) {
            CavePlan plan = CaveGen.generate(seed, p);
            assertEquals(List.of(), Checks.certify(plan), seed + "/" + p.id());
            for (String t : TARGETS) assertNotNull(plan.targets.get(t), seed + "/" + p.id() + " has no " + t);
        }
    }

    @Test
    void chamberTwoAndTheLookoutAreAGentleWalkAndSoIsEveryOtherTarget() {
        for (Palette p : CavePreviewTest.palettes(new ArrayList<>()).values()) for (long seed : CavePreviewTest.SEEDS) {
            CavePlan plan = CavePreviewTest.plan(seed, p);
            Checks.Result walk = Checks.gentle(Checks.of(plan), plan.spawn, 1, plan.h - 2);
            for (var e : plan.targets.entrySet()) {
                int[] t = e.getValue();
                assertTrue(walk.reaches(t[0], t[1], t[2]), seed + "/" + p.id() + ": " + e.getKey() + " needs a jump");
            }
        }
    }

    @Test
    void theVisibleWalkwayIsLitToSixOrMore() {
        for (Palette p : CavePreviewTest.palettes(new ArrayList<>()).values()) for (long seed : CavePreviewTest.SEEDS) {
            CavePlan plan = CavePreviewTest.plan(seed, p);
            Light vis = Light.visible(plan);
            Checks.Result walk = Checks.gentle(Checks.of(plan), plan.spawn, 1, plan.h - 2);
            double sum = 0;
            for (Checks.Stand st : walk.reached().values()) sum += Light.feet(plan, vis, st);
            double mean = sum / walk.reached().size();
            assertTrue(mean >= Checks.VISIBLE_WALK_MIN, seed + "/" + p.id() + ": visible walkway light " + mean);
        }
    }

    @Test
    void aStepUpOfAWholeBlockIsAJumpAndIsRefused() {
        CavePlan plan = CavePreviewTest.plan(1, CavePreviewTest.first());
        int[] s = plan.spawn;
        // Wall the spawn in with full blocks one high: a walker could jump them but not step them.
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) plan.set(s[0] + dx, s[1], s[2] + dz, "minecraft:stone");
        List<String> problems = Checks.certify(plan);
        assertTrue(problems.stream().anyMatch(x -> x.endsWith("needs a jump")), problems.toString());
        CavePreviewTest.CACHE.remove("1/" + CavePreviewTest.first().id());
    }

    @Test
    void aDarkWalkIsRefused() {
        CavePlan plan = CaveGen.generate(2, CavePreviewTest.first());
        // Take every lamp, lantern and glowing block out of the cave.
        for (int x = 0; x < plan.w; x++) for (int y = 0; y < plan.h; y++) for (int z = 0; z < plan.d; z++)
            if (Blocks.glow(plan.get(x, y, z)) > 0) plan.set(x, y, z, Blocks.passable(plan.get(x, y, z)) ? Blocks.AIR : "minecraft:stone");
        List<String> problems = Checks.certify(plan);
        assertTrue(problems.stream().anyMatch(x -> x.startsWith("dark ")), problems.toString());
        assertTrue(problems.stream().anyMatch(x -> x.startsWith("visible walkway light")), problems.toString());
    }

    @Test
    void aHazardIsRefused() {
        CavePlan plan = CaveGen.generate(3, CavePreviewTest.first());
        int[] s = plan.spawn;
        plan.set(s[0] + 1, s[1] - 1, s[2], "minecraft:magma_block");
        assertTrue(Checks.certify(plan).stream().anyMatch(x -> x.startsWith("hazard ")));
    }
}
