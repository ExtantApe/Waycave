package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import com.extantape.waycave.rebuild.BoxCheck.Box;
import com.extantape.waycave.rebuild.Seeded;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The rebuild journal in cave.yml (K986): written before the first block moves, kept until every block and gate has
 * passed, and read back after a restart as a cut-short rebuild that keeps the cave closed and refuses to build.
 */
class CaveJournalTest {
    static final String SHA = "a".repeat(64);
    static final Box BOX = new Box(0, 60, 0, 9, 69, 9);
    static final Seeded.Backup BACKUP = new Seeded.Backup("20261202-120000", SHA, SHA, SHA, BOX);

    Path root;
    File file;

    @BeforeEach
    void plan() throws Exception {
        root = Files.createTempDirectory("waycave-journal");
        file = root.resolve("cave.yml").toFile();
        YamlConfiguration y = new YamlConfiguration();
        y.set("plan", CaveLayout.toMap(CaveLayout.fresh(7)));
        y.set("built", "");
        Files.writeString(file.toPath(), y.saveToString());
    }

    @AfterEach
    void cleanUp() throws Exception {
        // Only the two files these tests can make, then the folder they were given.
        Files.deleteIfExists(file.toPath());
        Files.deleteIfExists(root.resolve("cave.yml.tmp"));
        Files.deleteIfExists(root);
    }

    Cave loaded() {
        Cave c = new Cave(null, file);
        c.load();
        return c;
    }

    static Seeded.Cave seeded() {
        return new Seeded.Cave(20261129L, "waywillow", BOX, new double[] {4.5, 61, 4.5, 0}, Map.of(), BACKUP);
    }

    @Test
    void startRebuildWritesTheJournalToDiskBeforeAnyBlockMoves() {
        Cave c = loaded();
        assertFalse(c.interrupted());
        assertTrue(c.startRebuild(BACKUP));
        assertTrue(c.interrupted());
        Cave again = loaded(); // as after a crash
        assertTrue(again.interrupted(), "the journal is on disk");
        assertEquals(BACKUP, again.journal());
        assertFalse(again.needsBuild(), "a cut-short rebuild is never built over");
        assertFalse(Files.exists(root.resolve("cave.yml.tmp")), "the atomic write leaves no temp file");
    }

    @Test
    void aSecondRebuildCantStartOverAJournal() {
        Cave c = loaded();
        assertTrue(c.startRebuild(BACKUP));
        assertFalse(c.startRebuild(BACKUP));
    }

    @Test
    void theJournalStaysWhileTheGatesGoInAndGoesOnlyWhenTheyPass() {
        Cave c = loaded();
        assertTrue(c.startRebuild(BACKUP));
        assertTrue(c.recordSeeded(seeded()));
        Cave midway = loaded(); // a restart while the gates were being placed
        assertTrue(midway.interrupted(), "the cave stays closed and undo keeps its backup");
        assertNotNull(midway.seeded());
        assertTrue(CaveRebuild.closed(null, midway.interrupted(), false, true));
        assertTrue(c.finishRebuild());
        Cave after = loaded();
        assertFalse(after.interrupted());
        assertNotNull(after.seeded());
        assertFalse(CaveRebuild.closed(null, after.interrupted(), false, true));
    }

    @Test
    void finishWithoutAJournalOrASeededCaveRefuses() {
        Cave c = loaded();
        assertFalse(c.finishRebuild(), "nothing was started");
        assertFalse(c.recordSeeded(seeded()), "no journal, so no seeded cave may be recorded");
        assertTrue(c.startRebuild(BACKUP));
        assertFalse(c.finishRebuild(), "the blocks haven't passed yet");
        assertTrue(c.interrupted());
    }

    @Test
    void ensureBuiltRefusesOverACutShortRebuild() throws Exception {
        Cave c = loaded();
        assertTrue(c.startRebuild(BACKUP));
        List<String> problems = c.ensureBuilt(null).get();
        assertEquals(1, problems.size());
        assertTrue(problems.get(0).contains("cut short"), problems.get(0));
        assertTrue(c.recordSeeded(seeded()));
        assertFalse(c.ensureBuilt(null).get().isEmpty(), "a seeded cave with its journal still refuses, unless the rebuild is placing its gates");
    }

    @Test
    void undoOfAFinishedRebuildWritesItsJournalBeforeAnyBlockMoves() {
        Cave c = loaded();
        assertFalse(c.startUndo(BACKUP), "nothing rebuilt, nothing to undo");
        assertTrue(c.startRebuild(BACKUP));
        assertTrue(c.recordSeeded(seeded()));
        assertTrue(c.finishRebuild());
        assertFalse(c.startUndo(new Seeded.Backup("20261202-130000", SHA, SHA, SHA, BOX)), "another backup isn't this cave's");
        assertTrue(c.startUndo(BACKUP));
        Cave stopped = loaded(); // a restart partway through the undo
        assertTrue(stopped.interrupted(), "the journal is on disk, so the cave stays closed");
        assertEquals(BACKUP, stopped.journal());
        assertNotNull(stopped.seeded());
        assertTrue(CaveRebuild.closed(null, stopped.interrupted(), false, true));
        assertTrue(stopped.startUndo(BACKUP), "a second undo picks up the same backup");
    }

    @Test
    void undoRefusesWhenCaveYmlCantBeRead() throws Exception {
        Files.writeString(file.toPath(), "rebuilding: [unclosed");
        Cave c = loaded();
        assertFalse(c.readable());
        assertFalse(c.startUndo(BACKUP));
        assertTrue(CaveRebuild.closed(null, c.interrupted(), false, c.readable()), "unreadable cave.yml keeps the cave closed");
    }
}
