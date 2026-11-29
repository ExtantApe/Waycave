package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import com.extantape.waycave.CaveLayout.Plan;
import com.extantape.waycave.CaveLayout.Socket;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Gate names stay visible: the clear zones, the new vines, the light, and the command for a cave already built. */
class ClearViewTest {
    @Test
    void aGateZoneReachesFiveBlocksToEachSideAndSixInFront() {
        ClearZones south = new ClearZones().facing(0, 0, 'S', ClearZones.GATE_SIDE);
        assertTrue(south.contains(5, 6) && south.contains(-5, 0) && south.contains(0, -3));
        assertFalse(south.contains(6, 0) || south.contains(0, 7) || south.contains(0, -4));
        ClearZones west = new ClearZones().facing(10, 20, 'W', ClearZones.SIGN_SIDE);
        assertTrue(west.contains(4, 28) && west.contains(13, 12));
        assertFalse(west.contains(3, 20) || west.contains(14, 20) || west.contains(10, 29));
        ClearZones round = new ClearZones().around(0, 5, 7);
        assertTrue(round.contains(7, 5) && round.contains(0, -2));
        assertFalse(round.contains(6, 11));
    }

    @Test
    void noVineHangsInAnyClearZoneOfANewCaveAndEveryGatePlaceHasOne() {
        for (long seed = 1; seed <= 60; seed++) {
            CaveShape shape = new CaveShape(CaveTest.planFor(seed, 1 + (int) (seed % 7), 3));
            for (int x = shape.minX; x < shape.minX + shape.width; x++) {
                for (int z = shape.minZ; z < shape.minZ + shape.depth; z++) {
                    if (shape.zones().contains(x, z)) assertEquals(-1, shape.vineBottomAt(x, z), "seed " + seed + " vine at " + x + " " + z);
                }
            }
            for (Socket s : shape.plan.sockets()) {
                int fx = CaveShape.dx(s.facing()), fz = CaveShape.dz(s.facing());
                for (int d = 0; d <= 6; d++) {
                    for (int a = -5; a <= 5; a++) assertTrue(shape.zones().contains(s.x() + fx * d + fz * a, s.z() + fz * d + fx * a));
                }
            }
        }
    }

    @Test
    void vinesHaveUnevenLengthsBareStretchesAndBerriesOnSomeSegmentsOnly() {
        CaveShape shape = new CaveShape(CaveTest.planFor(11, 5, 3));
        Set<Integer> lengths = new HashSet<>();
        int open = 0, vines = 0, segments = 0, berries = 0, bareSquares = 0;
        for (int x = shape.minX; x < shape.minX + shape.width; x++) {
            for (int z = shape.minZ; z < shape.minZ + shape.depth; z++) {
                if (!shape.open(x, z)) continue;
                open++;
                int bottom = shape.vineBottomAt(x, z);
                if (bare(shape, x, z)) bareSquares++;
                if (bottom < 0) continue;
                vines++;
                assertTrue(bottom >= shape.floorAt(x, z) + 3, "never in anyone's way");
                lengths.add(shape.topAt(x, z) - bottom + 1);
                for (int y = bottom; y <= shape.topAt(x, z); y++) {
                    segments++;
                    if (shape.berryAt(x, y, z)) berries++;
                }
            }
        }
        assertTrue(lengths.size() >= 4, "lengths " + lengths);
        assertTrue(vines > open / 20 && vines < open / 3, vines + " vines over " + open + " columns");
        assertTrue(bareSquares > 50, "bare stretches: " + bareSquares);
        double share = berries / (double) segments;
        assertTrue(share > 0.2 && share < 0.47, "berries on " + share);
    }

    /** The middle of a seven by seven square of open ground with no vine in it. */
    private static boolean bare(CaveShape shape, int x, int z) {
        for (int a = -3; a <= 3; a++) {
            for (int b = -3; b <= 3; b++) if (!shape.open(x + a, z + b) || shape.vineBottomAt(x + a, z + b) >= 0) return false;
        }
        return true;
    }

    @Test
    void everyWalkableBlockOfANewCaveStaysLitWithInvisibleLightsAboveHeadsAndClearOfVines() {
        for (long seed = 1; seed <= 25; seed++) {
            CaveShape shape = new CaveShape(CaveTest.planFor(seed, 1 + (int) (seed % 7), 3));
            assertTrue(shape.dimmest() >= CaveShape.MIN_LIGHT, "seed " + seed + " dimmest " + shape.dimmest());
            int lights = 0;
            for (int x = shape.minX; x < shape.minX + shape.width; x++) {
                for (int z = shape.minZ; z < shape.minZ + shape.depth; z++) {
                    int y = shape.fillLightAt(x, z);
                    if (y < 0) continue;
                    lights++;
                    assertTrue(y >= shape.floorAt(x, z) && y <= shape.topAt(x, z));
                    assertTrue(shape.vineBottomAt(x, z) < 0 || y < shape.vineBottomAt(x, z));
                }
            }
            assertTrue(lights > 0, "the berries alone aren't enough, so the lights are doing the work");
        }
    }

    @Test
    void theLightModelCanFindADarkSpotAndFillsIt() {
        LightField f = new LightField(20, 6, 1);
        for (int x = 0; x < 20; x++) for (int y = 0; y < 6; y++) f.clear(x, y, 0);
        assertEquals(0, f.standing(10, 0, 0));
        assertNull(f.fill(10, 0, 0, 9, (x, y, z) -> false), "no free cell, no light");
        assertArrayEquals(new int[] {10, 2, 0}, f.fill(10, 0, 0, 9, (x, y, z) -> true));
        assertEquals(11, f.standing(10, 0, 0));
        assertNull(f.fill(10, 0, 0, 9, (x, y, z) -> true), "already lit");
        assertTrue(f.standing(17, 0, 0) < 9);
    }

    /** A cave as the old builder left it: berry vines in a dense grid, in and out of the zones, and nothing else shining. */
    private static ClearPlan.Probe oldCave(CaveShape shape, Set<ClearPlan.Spot> gone, Set<ClearPlan.Spot> lit) {
        return new ClearPlan.Probe() {
            private boolean vine(int x, int y, int z) {
                return Math.floorMod(x, 3) == 0 && Math.floorMod(z, 3) == 0 && y >= shape.floorAt(x, z) + 3 && y <= shape.topAt(x, z);
            }

            @Override
            public ClearPlan.Cell at(int x, int y, int z) {
                ClearPlan.Spot s = new ClearPlan.Spot(x, y, z);
                if (lit.contains(s)) return ClearPlan.Cell.THROUGH;
                return vine(x, y, z) && !gone.contains(s) ? ClearPlan.Cell.HANGING : ClearPlan.Cell.AIR;
            }

            @Override
            public int shines(int x, int y, int z) {
                ClearPlan.Spot s = new ClearPlan.Spot(x, y, z);
                if (lit.contains(s)) return LightField.FILL_LEVEL;
                return vine(x, y, z) && !gone.contains(s) ? CaveShape.VINE_LIGHT : 0;
            }
        };
    }

    @Test
    void clearingABuiltCaveTakesOnlyZoneVinesKeepsItLitAndASecondRunFindsNothing() {
        CaveShape shape = new CaveShape(CaveTest.planFor(7, 4, 3));
        ClearPlan plan = ClearPlan.of(shape, shape.zones(), oldCave(shape, Set.of(), Set.of()));
        assertFalse(plan.remove().isEmpty());
        assertFalse(plan.lights().isEmpty());
        assertTrue(plan.dim().isEmpty(), "dim: " + plan.dim());
        for (ClearPlan.Spot s : plan.remove()) assertTrue(shape.zones().contains(s.x(), s.z()), "outside a zone: " + s);
        ClearPlan again = ClearPlan.of(shape, shape.zones(), oldCave(shape, Set.copyOf(plan.remove()), Set.copyOf(plan.lights())));
        assertTrue(again.nothingToDo(), again.remove().size() + " to remove, " + again.lights().size() + " lights");
    }

    @Test
    void theUndoRecordKeepsWhatWasThereFirstAndSurvivesSaving(@TempDir Path dir) throws IOException {
        ClearRecord r = new ClearRecord("cave", "1:x");
        r.add(1, 2, 3, "minecraft:cave_vines[age=25,berries=true]", "minecraft:air");
        r.add(1, 2, 3, "minecraft:air", "minecraft:light[level=13,waterlogged=false]");
        r.add(4, 5, 6, "minecraft:air", "minecraft:light[level=13,waterlogged=false]");
        r.add(4, 5, 6, "minecraft:light[level=13,waterlogged=false]", "minecraft:air");
        assertEquals(1, r.changes.size(), "back to how it was, so forgotten");
        File file = dir.resolve("clearview-undo.yml").toFile();
        r.save(file);
        ClearRecord back = ClearRecord.load(file);
        assertEquals(r.changes, back.changes);
        assertEquals("minecraft:cave_vines[age=25,berries=true]", back.changes.get("1 2 3").before());
        assertTrue(back.fits("cave", "1:x"));
        assertFalse(back.fits("cave", "1:y"), "not after the cave is built again");
        assertNull(ClearRecord.load(dir.resolve("none.yml").toFile()));
        Files.writeString(file.toPath(), "world: cave\nbuilt: a\nchanges:\n- broken\n");
        assertThrows(IOException.class, () -> ClearRecord.load(file), "a bad record is never treated as empty");
    }

    @Test
    void anExistingPlanIsUnchangedSoAnUpgradeNeverRebuildsTheCave() {
        assertEquals(1, Cave.BUILD_VERSION);
        Plan plan = CaveTest.planFor(3, 3, 2);
        assertEquals(CaveLayout.toMap(plan), CaveLayout.toMap(new CaveShape(plan).plan));
    }
}
