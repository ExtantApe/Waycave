package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import com.extantape.waycave.CaveStays.Stay;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.GameMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** K1031: what each player gets back on leaving the cave survives a restart, and fails closed when it can't be read. */
class CaveStaysTest {
    private static final Logger LOG = Logger.getLogger("CaveStaysTest");
    @TempDir Path dir;

    private File file() { return dir.resolve(CaveStays.FILE).toFile(); }

    @Test
    void aStaySurvivesARestartAndGoesWhenThePlayerLeaves() {
        UUID id = UUID.randomUUID();
        Stay stay = new Stay(GameMode.CREATIVE, 7, 2.5f, 13.0);
        new CaveStays(file(), LOG).put(id, stay);
        CaveStays again = new CaveStays(file(), LOG);
        assertEquals(stay, again.get(id));
        again.remove(id);
        assertNull(new CaveStays(file(), LOG).get(id));
    }

    @Test
    void anAllUnknownStayIsStillKept() {
        UUID id = UUID.randomUUID();
        new CaveStays(file(), LOG).put(id, Stay.UNKNOWN);
        assertEquals(Stay.UNKNOWN, new CaveStays(file(), LOG).get(id));
    }

    @Test
    void aBadValueIsUnknownOnItsOwn() throws IOException {
        UUID id = UUID.randomUUID();
        Files.writeString(file().toPath(), "players:\n  " + id + ":\n    mode: FLYING\n    food: 99\n    saturation: 3.0\n    health: -2\n");
        Stay stay = new CaveStays(file(), LOG).get(id);
        assertEquals(new Stay(null, null, 3.0f, null), stay);
    }

    @Test
    void anUnreadableFileIsMovedAsideAndEveryoneLastSeenBeforeIsOwedAnUnknownState() throws IOException {
        Files.writeString(file().toPath(), "players: [this isn't: valid\n  - yaml");
        long before = System.currentTimeMillis() - 60_000;
        CaveStays stays = new CaveStays(file(), LOG);
        assertTrue(stays.lostRecords());
        try (var files = Files.list(dir)) {
            assertTrue(files.anyMatch(p -> p.getFileName().toString().startsWith("cave-stays.broken-")), "kept for an admin");
        }
        UUID id = UUID.randomUUID();
        assertEquals(Stay.UNKNOWN, stays.owed(id, before));
        assertNull(stays.owed(id, 0), "never seen before: nothing owed");
        assertNull(stays.owed(id, System.currentTimeMillis() + 60_000), "seen since: their own record would be there");
        // The fresh file remembers, after a restart too.
        assertEquals(Stay.UNKNOWN, new CaveStays(file(), LOG).owed(id, before));
    }

    @Test
    void unknownGivesBackFullFoodAndFullHealth() {
        Stay u = Stay.UNKNOWN;
        assertEquals(20, u.foodOrFull());
        assertEquals(20.0, u.healthOr(20.0));
        assertEquals(24.0, u.healthOr(24.0));
        assertEquals(5f, u.saturationOrDefault(20));
    }

    @Test
    void givenBackValuesStayInRange() {
        Stay s = new Stay(GameMode.SURVIVAL, 6, 15f, 40.0);
        assertEquals(6, s.foodOrFull());
        assertEquals(6f, s.saturationOrDefault(6), "saturation never above food");
        assertEquals(20.0, s.healthOr(20.0), "never above the player's maximum");
        assertEquals(1.0, new Stay(null, null, null, 0.2).healthOr(20.0), "never below half a heart");
    }
}
