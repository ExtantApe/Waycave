package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class StationChangesTest {
    @Test
    void nothingChangedSaysNothing() {
        assertEquals("", StationChanges.describe(Map.of("a", "g"), Map.of("a", "g")));
    }

    @Test
    void aNewWorldNamesItsGroup() {
        assertEquals("new: farm (group family)", StationChanges.describe(Map.of("a", "family"), Map.of("a", "family", "farm", "family")));
    }

    @Test
    void aRemovedWorldIsGone() {
        assertEquals("gone: b", StationChanges.describe(Map.of("a", "g", "b", "g"), Map.of("a", "g")));
    }

    @Test
    void aWorldInAnotherGroupHasMoved() {
        assertEquals("a moved from group kids to adults", StationChanges.describe(Map.of("a", "kids"), Map.of("a", "adults")));
    }

    @Test
    void everythingAtOnceIsListedInOrder() {
        String said = StationChanges.describe(Map.of("a", "x", "b", "x", "c", "x"), Map.of("a", "y", "c", "x", "d", "z"));
        assertEquals("new: d (group z); gone: b; a moved from group x to y", said);
    }
}
