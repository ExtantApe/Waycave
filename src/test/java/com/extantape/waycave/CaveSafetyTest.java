package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.configuration.MemoryConfiguration;
import org.junit.jupiter.api.Test;

/** A config.yml that can't be used still leaves the cave harm-free with no hostile mobs (D371, D381). */
class CaveSafetyTest {
    @Test
    void aBrokenConfigKeepsTheCaveHarmFreeEvenIfTheFileTurnsItOff() {
        MemoryConfiguration c = new MemoryConfiguration();
        c.set("cave.harm-free", false);
        assertTrue(CaveSafety.failClosed(c).harmFree());
    }

    @Test
    void aBrokenConfigKeepsEveryHostileMobOutEvenTheChosenOnes() {
        MemoryConfiguration c = new MemoryConfiguration();
        c.set("cave.hostile-mobs-from", java.util.List.of("mobsquad", "citizens"));
        assertTrue(CaveSafety.failClosed(c).hostileMobsFrom().isEmpty());
    }

    @Test
    void theCaveWorldIsStillReadFromTheFile() {
        MemoryConfiguration c = new MemoryConfiguration();
        c.set("cave.world", " madeupcave ");
        assertEquals("madeupcave", CaveSafety.failClosed(c).world());
    }

    @Test
    void withNoWorldNameTheDefaultIsGuarded() {
        assertEquals(CaveSafety.DEFAULT_WORLD, CaveSafety.failClosed(new MemoryConfiguration()).world());
        MemoryConfiguration blank = new MemoryConfiguration();
        blank.set("cave.world", "  ");
        assertEquals(CaveSafety.DEFAULT_WORLD, CaveSafety.failClosed(blank).world());
        assertEquals(CaveSafety.DEFAULT_WORLD, CaveSafety.failClosed(null).world());
    }

    @Test
    void aConfigThatThrowsWhenReadStillGivesTheSafeAnswer() {
        MemoryConfiguration throwing = new MemoryConfiguration() {
            @Override
            public String getString(String path) {
                throw new IllegalStateException("made up");
            }
        };
        CaveSafety safety = CaveSafety.failClosed(throwing);
        assertEquals(CaveSafety.DEFAULT_WORLD, safety.world());
        assertTrue(safety.harmFree());
        assertTrue(safety.hostileMobsFrom().isEmpty());
    }
}
