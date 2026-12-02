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
    void onlySurvivalPlayersAreSwitchedToAdventure() {
        assertEquals(GameMode.ADVENTURE, CaveHaven.onEnter(GameMode.SURVIVAL));
        for (GameMode other : List.of(GameMode.ADVENTURE, GameMode.CREATIVE, GameMode.SPECTATOR)) assertNull(CaveHaven.onEnter(other), other.name());
    }
}
