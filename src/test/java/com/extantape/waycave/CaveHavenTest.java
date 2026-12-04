package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import com.extantape.waycave.CaveHaven.Hit;
import java.util.List;
import org.bukkit.GameMode;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.junit.jupiter.api.Test;

/** D371: nobody is hurt or gets hungry in the cave, and it's played in adventure mode. */
class CaveHavenTest {
    @Test
    void everyKindOfDamageIsCancelledApartFromKillAndTheVoid() {
        for (DamageCause cause : DamageCause.values()) {
            if (cause == DamageCause.KILL || cause == DamageCause.VOID) continue;
            assertEquals(Hit.CANCEL, CaveHaven.hit(cause), cause.name());
        }
    }

    @Test
    void theVoidIsCancelledAndThePlayerIsPutBackAtTheSpawn() {
        assertEquals(Hit.CANCEL_AND_RESCUE, CaveHaven.hit(DamageCause.VOID));
    }

    @Test
    void killStillWorksAsAnAdminsLastResort() {
        assertEquals(Hit.LET_THROUGH, CaveHaven.hit(DamageCause.KILL));
    }

    @Test
    void hungerNeverDropsButEatingStillWorks() {
        assertTrue(CaveHaven.stopsHunger(20, 19));
        assertTrue(CaveHaven.stopsHunger(5, 0));
        assertFalse(CaveHaven.stopsHunger(10, 14));
        assertFalse(CaveHaven.stopsHunger(20, 20));
    }

    @Test
    void everyoneInTheCavePlaysInAdventure() {
        for (GameMode m : List.of(GameMode.SURVIVAL, GameMode.CREATIVE, GameMode.SPECTATOR)) {
            assertEquals(GameMode.ADVENTURE, CaveHaven.inCave(m, false, GameMode.CREATIVE), m.name());
        }
        assertNull(CaveHaven.inCave(GameMode.ADVENTURE, false, GameMode.SURVIVAL));
    }

    @Test
    void theKeepModePermissionKeepsTheirOwnMode() {
        // Multiverse put them in adventure on the way in: they go back to their own mode.
        assertEquals(GameMode.CREATIVE, CaveHaven.inCave(GameMode.ADVENTURE, true, GameMode.CREATIVE));
        assertNull(CaveHaven.inCave(GameMode.CREATIVE, true, GameMode.CREATIVE));
        // Their own mode is unknown: left as they are, never guessed.
        assertNull(CaveHaven.inCave(GameMode.SPECTATOR, true, null));
    }

    @Test
    void changesOutOfAdventureAreRefusedInTheCaveUnlessTheyKeepTheirMode() {
        for (GameMode m : List.of(GameMode.SURVIVAL, GameMode.CREATIVE, GameMode.SPECTATOR)) {
            assertTrue(CaveHaven.refusesChange(m, false), m.name());
            assertFalse(CaveHaven.refusesChange(m, true), m.name());
        }
        assertFalse(CaveHaven.refusesChange(GameMode.ADVENTURE, false));
    }

    @Test
    void onTheWayOutMultiverseWinsSoTheTwoNeverFight() {
        // A creative builder leaving for a survival world gets survival, never their creative mode.
        assertEquals(GameMode.SURVIVAL, CaveHaven.onLeave(GameMode.SURVIVAL, GameMode.CREATIVE, GameMode.SURVIVAL));
        assertEquals(GameMode.CREATIVE, CaveHaven.onLeave(GameMode.CREATIVE, GameMode.SURVIVAL, GameMode.CREATIVE));
        assertEquals(GameMode.ADVENTURE, CaveHaven.onLeave(GameMode.ADVENTURE, GameMode.SURVIVAL, GameMode.ADVENTURE));
    }

    @Test
    void whereMultiverseLeavesThemAloneTheyGetTheirOwnMode() {
        assertEquals(GameMode.CREATIVE, CaveHaven.onLeave(null, GameMode.CREATIVE, GameMode.SURVIVAL));
        assertEquals(GameMode.SPECTATOR, CaveHaven.onLeave(null, GameMode.SPECTATOR, null));
        assertEquals(GameMode.ADVENTURE, CaveHaven.onLeave(null, GameMode.ADVENTURE, GameMode.ADVENTURE));
    }

    @Test
    void unknownIsSurvivalAndNobodyStaysInAdventureOutsideTheCave() {
        assertEquals(GameMode.SURVIVAL, CaveHaven.onLeave(null, null, GameMode.CREATIVE));
        assertEquals(GameMode.SURVIVAL, CaveHaven.onLeave(null, null, null));
        assertEquals(GameMode.SURVIVAL, CaveHaven.onLeave(null, GameMode.ADVENTURE, GameMode.SURVIVAL));
        assertEquals(GameMode.SURVIVAL, CaveHaven.onLeave(null, GameMode.ADVENTURE, null));
    }
}
