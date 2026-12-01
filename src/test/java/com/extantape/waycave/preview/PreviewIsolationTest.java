package com.extantape.waycave.preview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.GameMode;
import org.bukkit.generator.ChunkGenerator;
import org.junit.jupiter.api.Test;

/**
 * The preview worlds stay apart from a server's own: a visitor's gamemode there is adventure unless they run the preview,
 * and the preview won't open in worlds some other plugin loaded with its own generator. The bot suite
 * test/preview-multiverse.mjs checks the same on a server with Multiverse-Core and Multiverse-Inventories.
 */
class PreviewIsolationTest {
    @Test
    void visitorsAreInAdventureModeInThePreview() {
        for (GameMode m : new GameMode[] {GameMode.SURVIVAL, GameMode.CREATIVE, GameMode.SPECTATOR})
            assertEquals(GameMode.ADVENTURE, CavePreview.fit(true, false, m, null), m.name());
        assertNull(CavePreview.fit(true, false, GameMode.ADVENTURE, null));
        // Still adventure on a second change inside the preview (cave to meadow), with the first mode kept.
        assertEquals(GameMode.ADVENTURE, CavePreview.fit(true, false, GameMode.CREATIVE, GameMode.SURVIVAL));
    }

    @Test
    void previewAdminsKeepTheirMode() {
        for (GameMode m : GameMode.values()) assertNull(CavePreview.fit(true, true, m, null), m.name());
    }

    @Test
    void leavingGivesTheModeBackUnlessSomethingElseChangedIt() {
        assertEquals(GameMode.CREATIVE, CavePreview.fit(false, false, GameMode.ADVENTURE, GameMode.CREATIVE));
        assertEquals(GameMode.SURVIVAL, CavePreview.fit(false, true, GameMode.ADVENTURE, GameMode.SURVIVAL));
        assertNull(CavePreview.fit(false, false, GameMode.SURVIVAL, GameMode.CREATIVE), "another plugin set a mode on the way out");
        assertNull(CavePreview.fit(false, false, GameMode.ADVENTURE, null), "nothing saved, nothing changed");
    }

    @Test
    void unreadableSavedModeIsIgnored() {
        assertNull(CavePreview.modeNamed(null));
        assertNull(CavePreview.modeNamed("FLYING"));
        assertEquals(GameMode.CREATIVE, CavePreview.modeNamed("CREATIVE"));
    }

    @Test
    void worldsLoadedWithoutThePreviewsGeneratorKeepItClosed() {
        assertNull(CavePreview.foreign(CavePreview.CAVE, false, null, CavePreview.Void.class), "not loaded yet: the preview makes it");
        assertNull(CavePreview.foreign(CavePreview.CAVE, true, new CavePreview.Void(), CavePreview.Void.class));
        assertNull(CavePreview.foreign(CavePreview.MEADOW, true, new CavePreview.Meadow(), CavePreview.Meadow.class));
        String none = CavePreview.foreign(CavePreview.CAVE, true, null, CavePreview.Void.class);
        assertNotNull(none, "loaded with the server's own terrain");
        assertTrue(none.contains(CavePreview.CAVE), none);
        assertNotNull(CavePreview.foreign(CavePreview.CAVE, true, new ChunkGenerator() { }, CavePreview.Void.class));
        assertNotNull(CavePreview.foreign(CavePreview.MEADOW, true, new CavePreview.Void(), CavePreview.Meadow.class), "the cave's generator on the meadow");
        assertTrue(CavePreview.FOREIGN_HINT.contains("mv remove " + CavePreview.CAVE));
    }
}
