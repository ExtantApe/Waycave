package com.extantape.waycave.rebuild;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/** Every refusal before a rebuild or an undo, and that an unknown fact is always a refusal. */
class PreflightTest {
    static final long MB = 1024 * 1024;

    static Preflight.Facts good() {
        return new Preflight.Facts(20261129L, "waywillow", null, true, true, true, false, null, 0, null, List.of(), null, 10_000 * MB, 50 * MB);
    }

    static Preflight.Facts with(UnaryOperator<Object[]> change) {
        Preflight.Facts f = good();
        Object[] v = {f.seed(), f.look(), f.lookProblem(), f.caveReadable(), f.storeReadable(), f.oldCaveBuilt(), f.seeded(),
            f.busyWith(), f.playersInCave(), f.layoutProblem(), f.siteProblems(), f.boxProblem(), f.freeBytes(), f.backupBytes()};
        v = change.apply(v);
        @SuppressWarnings("unchecked") List<String> sites = (List<String>) v[10];
        return new Preflight.Facts((Long) v[0], (String) v[1], (String) v[2], (Boolean) v[3], (Boolean) v[4], (Boolean) v[5],
            (Boolean) v[6], (String) v[7], (Integer) v[8], (String) v[9], sites, (String) v[11], (Long) v[12], (Long) v[13]);
    }

    static void refuses(String why, UnaryOperator<Object[]> change, String words) {
        List<String> out = Preflight.rebuild(with(change));
        assertFalse(out.isEmpty(), why + " should refuse");
        assertTrue(out.stream().anyMatch(s -> s.contains(words)), why + ": expected a line with '" + words + "', got " + out);
    }

    @Test
    void goesAheadOnlyWhenEveryFactIsGood() {
        assertEquals(List.of(), Preflight.rebuild(good()));
    }

    @Test
    void refusesEachBadFact() {
        refuses("no seed", v -> { v[0] = null; return v; }, "seed");
        refuses("a look no file gives", v -> { v[1] = "neon"; v[2] = "there's no look by that name"; return v; }, "The look neon can't be used");
        refuses("no look", v -> { v[1] = null; return v; }, "No look was named");
        refuses("an unreadable look", v -> { v[2] = "no floor block"; return v; }, "can't be used");
        refuses("cave.yml unreadable", v -> { v[3] = false; return v; }, "cave.yml");
        refuses("gates.yml unreadable", v -> { v[4] = false; return v; }, "gates.yml");
        refuses("old cave not built", v -> { v[5] = false; return v; }, "isn't fully built");
        refuses("already rebuilt", v -> { v[6] = true; return v; }, "Undo that first");
        refuses("busy", v -> { v[7] = "the preview build"; return v; }, "Wait for the preview build");
        refuses("one player inside", v -> { v[8] = 1; return v; }, "1 person is in the cave");
        refuses("players inside", v -> { v[8] = 3; return v; }, "3 people are");
        refuses("no layout", v -> { v[9] = "certification failed 12 times"; return v; }, "No layout");
        refuses("a gate with no place", v -> { v[10] = List.of("No safe place in the new cave for 1 of 31 gates"); return v; }, "No safe place");
        refuses("foreign blocks in the box", v -> { v[11] = "Blocks that aren't the cave's are in the way."; return v; }, "aren't the cave's");
        refuses("not enough disk", v -> { v[12] = 60 * MB; return v; }, "Not enough free disk");
    }

    @Test
    void anUnknownFactIsARefusal() {
        refuses("cave.yml unknown", v -> { v[3] = null; return v; }, "cave.yml");
        refuses("gates.yml unknown", v -> { v[4] = null; return v; }, "gates.yml");
        refuses("built unknown", v -> { v[5] = null; return v; }, "isn't fully built");
        refuses("seeded unknown", v -> { v[6] = null; return v; }, "Couldn't tell whether the cave was already rebuilt");
        refuses("players unknown", v -> { v[8] = null; return v; }, "Couldn't tell who is in the cave");
        refuses("sites not worked out", v -> { v[10] = null; return v; }, "weren't worked out");
        refuses("free disk unknown", v -> { v[12] = null; return v; }, "Couldn't tell whether there's room");
        refuses("backup size unknown", v -> { v[13] = null; return v; }, "Couldn't tell whether there's room");
        refuses("backup size zero", v -> { v[13] = 0L; return v; }, "Couldn't tell whether there's room");
    }

    @Test
    void diskMustHoldTwiceTheBackupAndAMargin() {
        long backup = 100 * MB;
        long need = backup * 2 + Preflight.DISK_MARGIN;
        assertEquals(List.of(), Preflight.disk(need, backup));
        assertFalse(Preflight.disk(need - 1, backup).isEmpty());
    }

    @Test
    void everyShippedLookIsAllowed() {
        for (String look : List.of("waywillow", "waymaple", "warpglow", "palebloom", "warpglow-full", "palebloom-full")) {
            assertEquals(List.of(), Preflight.rebuild(with(v -> { v[1] = look; return v; })), look);
        }
    }

    @Test
    void undoGoesAheadOnlyWithAWholeBackupAndNobodyInside() {
        assertEquals(List.of(), Preflight.undo(true, null, null, 0));
        assertTrue(Preflight.undo(false, null, null, 0).get(0).contains("nothing to undo"));
        assertTrue(Preflight.undo(null, null, null, 0).get(0).contains("Couldn't tell"));
        assertTrue(Preflight.undo(true, "checksum differs", null, 0).get(0).contains("backup can't be used"));
        assertTrue(Preflight.undo(true, null, "a rebuild", 0).get(0).contains("Wait for a rebuild"));
        assertTrue(Preflight.undo(true, null, null, 2).get(0).contains("2 people are"));
        assertTrue(Preflight.undo(true, null, null, null).get(0).contains("Couldn't tell who"));
    }
}
