package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.Set;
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
}
