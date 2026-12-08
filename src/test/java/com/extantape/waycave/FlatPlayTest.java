package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.GameMode;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityPotionEffectEvent.Cause;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.junit.jupiter.api.Test;

/**
 * How players play in a flat world (owner, 2026-12-07: "Always creative", player-vs-player damage "Off -- cant break
 * bedrock at bottom though"). The live behaviour is in test/flatworlds.mjs.
 */
class FlatPlayTest {
    @Test
    void everyoneIsPutInCreativeUnlessTheyKeepTheirMode() {
        for (GameMode m : GameMode.values()) {
            assertEquals(m == GameMode.CREATIVE ? null : GameMode.CREATIVE, FlatPlay.inFlat(m, false), m.name());
            assertNull(FlatPlay.inFlat(m, true), "keep-mode leaves " + m + " alone");
        }
    }

    @Test
    void noChangeOutOfCreativeIsAllowedUnlessTheyKeepTheirMode() {
        for (GameMode m : GameMode.values()) {
            assertEquals(m != GameMode.CREATIVE, FlatPlay.refusesChange(m, false), m.name());
            assertFalse(FlatPlay.refusesChange(m, true), "keep-mode allows " + m);
        }
    }

    @Test
    void onTheWayOutMultiverseWinsAndOtherwiseTheWorldsOwnModeApplies() {
        // Multiverse will set a mode: Waycave leaves it to Multiverse, so the two never fight
        assertNull(FlatPlay.onLeave(GameMode.CREATIVE, false, GameMode.SURVIVAL, GameMode.SURVIVAL, GameMode.SURVIVAL));
        // nobody enforces: the world's own mode, then the server's default
        assertEquals(GameMode.SURVIVAL, FlatPlay.onLeave(GameMode.CREATIVE, false, null, GameMode.SURVIVAL, GameMode.ADVENTURE));
        assertEquals(GameMode.ADVENTURE, FlatPlay.onLeave(GameMode.CREATIVE, false, null, null, GameMode.ADVENTURE));
        // a creative world stays creative; there's nothing to take away
        assertNull(FlatPlay.onLeave(GameMode.CREATIVE, false, null, GameMode.CREATIVE, GameMode.SURVIVAL));
        // only the creative Waycave gave is taken away; a keep-mode player and any other mode are left alone
        assertNull(FlatPlay.onLeave(GameMode.CREATIVE, true, null, GameMode.SURVIVAL, GameMode.SURVIVAL));
        assertNull(FlatPlay.onLeave(GameMode.SPECTATOR, false, null, GameMode.SURVIVAL, GameMode.SURVIVAL));
        assertNull(FlatPlay.onLeave(GameMode.CREATIVE, false, null, null, null), "nothing known: left as is rather than guessed");
    }

    @Test
    void everyHitFromAnEntityOrABlockExplosionIsRefused() {
        for (DamageCause c : DamageCause.values()) assertTrue(FlatPlay.refusesHit(true, c), c.name());
        assertTrue(FlatPlay.refusesHit(false, DamageCause.BLOCK_EXPLOSION), "a respawn anchor a player set off");
        for (DamageCause c : new DamageCause[] {DamageCause.FALL, DamageCause.VOID, DamageCause.KILL, DamageCause.LAVA, DamageCause.FIRE_TICK}) {
            assertFalse(FlatPlay.refusesHit(false, c), c + " with no entity behind it is left to the game mode");
        }
    }

    @Test
    void harmfulEffectsFromThrownOrShotThingsAreRefusedAndNothingElse() {
        for (Cause c : new Cause[] {Cause.POTION_SPLASH, Cause.AREA_EFFECT_CLOUD, Cause.ARROW}) {
            assertTrue(FlatPlay.refusesEffect(c, PotionEffectTypeCategory.HARMFUL), c.name());
            assertFalse(FlatPlay.refusesEffect(c, PotionEffectTypeCategory.BENEFICIAL), c + " beneficial");
            assertFalse(FlatPlay.refusesEffect(c, PotionEffectTypeCategory.NEUTRAL), c + " neutral");
        }
        for (Cause c : new Cause[] {Cause.POTION_DRINK, Cause.COMMAND, Cause.PLUGIN, Cause.BEACON, Cause.FOOD}) {
            assertFalse(FlatPlay.refusesEffect(c, PotionEffectTypeCategory.HARMFUL), c + " isn't from another player");
        }
    }

    @Test
    void onlyTheBottomLayerIsTheFloor() {
        assertTrue(FlatPlay.isFloor(-64, -64));
        assertTrue(FlatPlay.isFloor(0, 0));
        assertFalse(FlatPlay.isFloor(-63, -64), "the dirt above it can be broken");
        assertFalse(FlatPlay.isFloor(-61, -64), "and the grass");
    }

    @Test
    void theFloorIsBedrockInWaycavesGround() {
        assertEquals(org.bukkit.Material.BEDROCK, FlatGround.layerAt(-64, -64));
        assertTrue(FlatPlay.isFloor(-64, -64));
    }
}
