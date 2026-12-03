package com.extantape.waycave.rebuild;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The box a rebuild clears: anything that isn't the old cave's and isn't air refuses it, as does a box out of height. */
class BoxCheckTest {
    static final BoxCheck.Box OLD = new BoxCheck.Box(0, 60, 0, 9, 70, 9);
    static final BoxCheck.Box UNION = new BoxCheck.Box(-5, 55, -5, 14, 75, 14);

    static Snapshot.Reader world(Map<String, String> blocks) {
        return (x, y, z) -> blocks.getOrDefault(x + " " + y + " " + z, OLD.contains(x, y, z) ? "minecraft:stone" : "minecraft:air");
    }

    @Test
    void emptyAirRoundTheOldCavePasses() {
        assertNull(BoxCheck.check(UNION, OLD, -64, 320, world(Map.of())));
    }

    @Test
    void aBlockOutsideTheOldCaveRefusesAndIsNamed() {
        Map<String, String> m = new HashMap<>();
        m.put("12 60 3", "minecraft:oak_planks");
        String why = BoxCheck.check(UNION, OLD, -64, 320, world(m));
        assertNotNull(why);
        assertTrue(why.contains("oak_planks at 12 60 3"), why);
    }

    @Test
    void anyBlockInsideTheOldCaveIsTheCaves() {
        assertNull(BoxCheck.check(UNION, OLD, -64, 320, world(Map.of("3 65 3", "minecraft:oak_planks"))));
    }

    @Test
    void caveAirCountsAsEmptyButAnUnreadableBlockRefuses() {
        assertNull(BoxCheck.check(UNION, OLD, -64, 320, world(Map.of("-5 55 -5", "minecraft:cave_air"))));
        Snapshot.Reader holes = (x, y, z) -> x == 13 && y == 74 && z == 0 ? null : OLD.contains(x, y, z) ? "minecraft:stone" : "minecraft:air";
        String why = BoxCheck.check(UNION, OLD, -64, 320, holes);
        assertNotNull(why);
        assertTrue(why.contains("unreadable at 13 74 0"), why);
    }

    @Test
    void refusesABoxPastTheWorldsHeightAtEitherEnd() {
        assertTrue(BoxCheck.check(UNION, OLD, 56, 320, world(Map.of())).contains("height"));
        assertTrue(BoxCheck.check(UNION, OLD, -64, 75, world(Map.of())).contains("height"));
    }

    @Test
    void theOldCavesBoundsCoverItsShellAndThreeBlocksPastFloorAndCeiling() {
        BoxCheck.Box b = BoxCheck.oldCave(100, 64, -50, -20, -30, 41, 61, 0, 9, 2);
        assertEquals(new BoxCheck.Box(78, 61, -82, 122, 76, -18), b);
        assertEquals(new BoxCheck.Box(-1, 0, 0, 3, 5, 3), new BoxCheck.Box(0, 0, 0, 3, 5, 3).union(new BoxCheck.Box(-1, 1, 1, 2, 2, 2)));
        assertThrows(IllegalArgumentException.class, () -> new BoxCheck.Box(1, 0, 0, 0, 0, 0));
    }
}
