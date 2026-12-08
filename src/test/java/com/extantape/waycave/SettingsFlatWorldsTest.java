package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import java.io.StringReader;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** flat-worlds.worlds in a config.yml that loads: a wrong shape falls back to the default, with one warning. */
class SettingsFlatWorldsTest {
    private static Settings.FlatList read(String yaml) {
        return Settings.flatWorlds(YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    void aListOfNamesIsUsedAsWritten() {
        Settings.FlatList f = read("flat-worlds:\n  worlds: [\" build_* \", kids_flatlands, \"\"]\n");
        assertEquals(List.of("build_*", "kids_flatlands"), f.patterns());
        assertNull(f.warning());
    }

    @Test
    void anExplicitEmptyListStillMeansNoFlatWorlds() {
        Settings.FlatList f = read("flat-worlds:\n  worlds: []\n");
        assertEquals(List.of(), f.patterns());
        assertNull(f.warning(), "a deliberate choice, not a mistake");
    }

    @Test
    void aMissingSettingUsesTheDefaultQuietly() {
        Settings.FlatList f = read("auto-worlds: true\n");
        assertEquals(FlatRules.DEFAULT_PATTERNS, f.patterns());
        assertNull(f.warning());
    }

    @Test
    void aWrongShapeFallsBackToTheDefaultWithOneWarning() {
        for (String yaml : List.of(
                "flat-worlds:\n  worlds: kids_flatlands\n",            // one name, not a list
                "flat-worlds:\n  worlds: 3\n",                         // a number
                "flat-worlds:\n  worlds:\n    name: kids_flatlands\n", // a section
                "flat-worlds:\n  worlds: [kids_flatlands, 3]\n",       // a list with something that isn't a name
                "flat-worlds:\n  worlds: [[kids_flatlands]]\n")) {     // a list inside a list
            Settings.FlatList f = read(yaml);
            assertEquals(FlatRules.DEFAULT_PATTERNS, f.patterns(), yaml);
            assertNotNull(f.warning(), yaml);
            assertTrue(f.warning().contains("flat-worlds.worlds"), yaml);
        }
    }
}
