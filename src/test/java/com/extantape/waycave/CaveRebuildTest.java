package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import com.extantape.waycave.rebuild.BoxCheck.Box;
import com.extantape.waycave.rebuild.Snapshot;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/** The parts of /gate rebuild that need no server: who may run it, its settings, and the undo window. */
class CaveRebuildTest {
    static Player playerWith(String... nodes) {
        Set<String> has = Set.of(nodes);
        return (Player) Proxy.newProxyInstance(CaveRebuildTest.class.getClassLoader(), new Class<?>[] {Player.class},
            (proxy, m, args) -> m.getName().equals("hasPermission") && args[0] instanceof String s ? has.contains(s) : null);
    }

    @Test void waycaveAdminAloneCantRebuildTheCave() {
        assertFalse(AdminCommand.allowed(playerWith("waycave.admin"), "rebuild"));
        assertTrue(AdminCommand.allowed(playerWith("waycave.admin"), "clearview"), "waycave.admin still covers the rest");
    }

    @Test void theRebuildNodeLetsAPlayerRebuild() {
        assertTrue(AdminCommand.allowed(playerWith("waycave.admin.rebuild"), "rebuild"));
    }

    @Test void aPlayerWithNoNodeCantRebuild() {
        assertFalse(AdminCommand.allowed(playerWith(), "rebuild"));
    }

    static Settings.Rebuild read(String yaml) {
        return Settings.readRebuild(YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test void defaultsAreTheDesignNotesRecommendations() {
        var r = read("");
        assertEquals(20261129L, r.seed());
        assertEquals("waywillow", r.look());
        assertFalse(r.wayportInArch());
        assertTrue(r.sealPassage());
        assertTrue(r.boardAtSpawn());
        assertFalse(r.monument());
        assertFalse(r.wallMap());
        assertEquals(0, r.undoDays());
    }

    @Test void unknownWordsInRebuildSettingsRefuseToLoad() {
        assertThrows(IllegalArgumentException.class, () -> read("rebuild:\n  arch-gate: maybe\n"));
        assertThrows(IllegalArgumentException.class, () -> read("rebuild:\n  passage: ajar\n"));
        assertThrows(IllegalArgumentException.class, () -> read("rebuild:\n  board: somewhere\n"));
        assertThrows(IllegalArgumentException.class, () -> read("rebuild:\n  undo-days: -1\n"));
    }

    @Test void eachOwnerChoiceIsAConfigChange() {
        var r = read("rebuild:\n  seed: 7\n  look: waystone\n  arch-gate: wayport\n  passage: open\n  board: off\n  monument: true\n  wall-map: true\n  undo-days: 30\n");
        assertEquals(7L, r.seed());
        assertEquals("waystone", r.look());
        assertTrue(r.wayportInArch());
        assertFalse(r.sealPassage());
        assertFalse(r.boardAtSpawn());
        assertTrue(r.monument());
        assertTrue(r.wallMap());
        assertEquals(30, r.undoDays());
    }

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 2, 12, 0);

    @Test void undoDaysZeroMeansAlways() {
        assertNull(CaveRebuild.tooOld("20200101-000000", 0, true, NOW));
    }

    @Test void anUndoInsideTheWindowGoesAhead() {
        assertNull(CaveRebuild.tooOld("20261130-120000", 3, true, NOW));
    }

    @Test void anUndoPastTheWindowIsRefused() {
        assertNotNull(CaveRebuild.tooOld("20261125-120000", 3, true, NOW));
    }

    @Test void aBackupWhoseDateCantBeReadIsRefused() {
        assertNotNull(CaveRebuild.tooOld("backup", 3, true, NOW));
        assertNotNull(CaveRebuild.tooOld("20261340-990000", 3, true, NOW));
    }

    @Test void aBackupDatedInTheFutureIsRefused() {
        assertNotNull(CaveRebuild.tooOld("20270101-000000", 3, true, NOW));
    }

    @Test void aCutShortRebuildCanAlwaysBeUndone() {
        assertNull(CaveRebuild.tooOld("20200101-000000", 3, false, NOW));
    }

    // --- what apply checks against its dry run ---

    @Test void aDryRunIsGoodForFifteenMinutesAndNoLonger() {
        long at = 1_000_000L;
        assertEquals(15 * 60 * 1000L, CaveRebuild.FRESH_MS);
        assertTrue(CaveRebuild.fresh(at, at));
        assertTrue(CaveRebuild.fresh(at, at + CaveRebuild.FRESH_MS), "exactly 15 minutes is still good");
        assertFalse(CaveRebuild.fresh(at, at + CaveRebuild.FRESH_MS + 1), "a millisecond past is stale");
        assertFalse(CaveRebuild.fresh(at, at - 1), "a clock that went backwards can't vouch for it");
    }

    static final String A = "a".repeat(64), B = "b".repeat(64);

    @Test void applyRefusesWhenGatesYmlOrCaveYmlChanged() {
        assertNull(CaveRebuild.filesChanged(A, B, A, B));
        assertNotNull(CaveRebuild.filesChanged(A, B, B, B), "gates.yml changed");
        assertNotNull(CaveRebuild.filesChanged(A, B, A, A), "cave.yml changed");
        assertNotNull(CaveRebuild.filesChanged(A, B, null, B), "gates.yml can't be read");
        assertNotNull(CaveRebuild.filesChanged(A, B, A, null), "cave.yml can't be read");
    }

    static Snapshot box(String corner) {
        return Snapshot.take("waycave", 0, 60, 0, 3, 3, 3, (x, y, z) -> x == 0 && y == 60 && z == 0 ? corner : "minecraft:stone");
    }

    @Test void applyRefusesWhenOneBlockInTheBoxChanged() throws Exception {
        String sha = Snapshot.sha256(box("minecraft:stone").encode());
        assertNull(CaveRebuild.boxChanged(sha, box("minecraft:stone")));
        String why = CaveRebuild.boxChanged(sha, box("minecraft:oak_planks"));
        assertNotNull(why);
        assertTrue(why.contains("dry again"), why);
    }

    // --- blocks with contents ---

    static final Box CAVE = new Box(0, 60, 0, 20, 80, 20);

    @Test void aChestInTheBoxIsARefusalThatNamesIt() {
        String why = CaveRebuild.contentsRefusal(CAVE, List.of(new CaveRebuild.Contents("minecraft:chest", 3, 61, 4)));
        assertNotNull(why);
        assertTrue(why.contains("chest at 3 61 4"), why);
        assertTrue(why.contains("1 block "), why);
    }

    @Test void blocksWithContentsOutsideTheBoxDontCount() {
        assertNull(CaveRebuild.contentsRefusal(CAVE, List.of(new CaveRebuild.Contents("minecraft:chest", 21, 61, 4),
            new CaveRebuild.Contents("minecraft:oak_sign", 3, 59, 4))));
        assertNull(CaveRebuild.contentsRefusal(CAVE, List.of()));
    }

    @Test void manyBlocksWithContentsAreCountedAndTheFirstFewNamed() {
        List<CaveRebuild.Contents> many = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) many.add(new CaveRebuild.Contents("minecraft:barrel", i, 62, 1));
        String why = CaveRebuild.contentsRefusal(CAVE, many);
        assertTrue(why.contains("12 blocks"), why);
        assertTrue(why.contains("barrel at 7 62 1"), why);
        assertFalse(why.contains("barrel at 8 62 1"), why);
        assertTrue(why.contains("and 4 more"), why);
    }

    // --- the guards: closed, and who may arrive ---

    @Test void theCaveIsClosedWhileBlocksMoveAndOpenDuringADryRun() {
        assertFalse(CaveRebuild.closed(null, false, false));
        assertFalse(CaveRebuild.closed("a rebuild dry run", false, false));
        assertTrue(CaveRebuild.closed("a cave rebuild", false, false));
        assertTrue(CaveRebuild.closed("a rebuild undo", false, false));
    }

    @Test void aCutShortOrFailedRebuildKeepsTheCaveClosedWithNothingRunning() {
        assertTrue(CaveRebuild.closed(null, true, false), "journal found at start");
        assertTrue(CaveRebuild.closed(null, false, true), "a put-back that didn't finish");
        assertTrue(CaveRebuild.closed("a rebuild dry run", true, false));
    }

    @Test void whileClosedNobodyArrivesFromElsewhere() {
        assertEquals(CaveRebuild.Guard.SEND_AWAY, CaveRebuild.guard(true, true, false, true));
    }

    @Test void whileClosedWithNoOtherWorldThePlayerIsKickedNotLeftInside() {
        assertEquals(CaveRebuild.Guard.KICK, CaveRebuild.guard(true, true, false, false));
    }

    @Test void someoneAlreadyInsideMayBeMovedWithinIt() {
        assertEquals(CaveRebuild.Guard.LET_IN, CaveRebuild.guard(true, true, true, false));
    }

    @Test void anOpenCaveOrAnotherWorldLetsEveryoneThrough() {
        assertEquals(CaveRebuild.Guard.LET_IN, CaveRebuild.guard(false, true, false, false));
        assertEquals(CaveRebuild.Guard.LET_IN, CaveRebuild.guard(true, false, false, false));
    }

    // --- test faults ---

    @Test void theFaultPropertyNamesStepsAndIgnoresBlanks() {
        assertEquals(List.of(), CaveRebuild.faults(null));
        assertEquals(List.of(), CaveRebuild.faults(" "));
        assertEquals(List.of("verify", "putback"), CaveRebuild.faults("verify, putback,,"));
    }

    @Test void onlyTheTestOnlyPluginCanTurnFaultsOn() {
        assertEquals("DenyHook", CaveRebuild.TEST_PLUGIN);
        String shipped = new String(readResource("/paper-plugin.yml")) + new String(readResource("/config.yml"));
        assertFalse(shipped.contains("rebuild-fault"), "no shipped file mentions the fault property");
        assertFalse(shipped.contains("DenyHook"), "the shipped plugin doesn't name or load the test plugin");
    }

    static byte[] readResource(String name) {
        try (var in = CaveRebuildTest.class.getResourceAsStream(name)) {
            return in.readAllBytes();
        } catch (java.io.IOException | NullPointerException e) {
            throw new AssertionError(name + " can't be read", e);
        }
    }
}
