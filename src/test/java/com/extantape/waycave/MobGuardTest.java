package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import com.extantape.waycave.MobGuard.Facts;
import com.extantape.waycave.MobGuard.Verdict;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;

class MobGuardTest {
    static final Facts HOSTILE = new Facts(true, false, false, false), STRAY = new Facts(false, false, false, false),
        PET = new Facts(false, true, false, false), NAMED = new Facts(false, false, true, false), PLUGINS = new Facts(false, false, false, true),
        PLUGINS_HOSTILE = new Facts(true, false, false, true), NAMED_HOSTILE = new Facts(true, false, true, false),
        CRITTER = new Facts(true, true, true, true, true), NPC = new Facts(true, false, true, true, true);

    /** Every way of spawning the server has, plus one it might add later. */
    static List<String> everyReason() {
        List<String> all = new java.util.ArrayList<>(java.util.Arrays.stream(SpawnReason.values()).map(Enum::name).toList());
        all.add("SOMETHING_NEW");
        return all;
    }

    @Test
    void naturalEggSpawnerAndBreedingSpawnsOfHostileOrUnownedMobsAreStopped() {
        for (String reason : List.of("NATURAL", "SPAWNER_EGG", "DISPENSE_EGG", "EGG", "SPAWNER", "TRIAL_SPAWNER", "BREEDING")) {
            assertEquals(Verdict.BLOCK, MobGuard.spawn(reason, HOSTILE), reason);
            assertEquals(Verdict.BLOCK, MobGuard.spawn(reason, STRAY), reason);
        }
    }

    @Test
    void petsNamedMobsAndOtherPluginsMobsAreNeverStoppedFromSpawning() {
        for (String reason : MobGuard.BLOCKED_SPAWNS) {
            for (Facts special : List.of(PET, NAMED, PLUGINS)) assertEquals(Verdict.LEAVE, MobGuard.spawn(reason, special), reason + " " + special);
        }
    }

    /** Only mobs we chose and other plugins' creatures: a named hostile from an egg or a spawner is still stopped. */
    @Test
    void aNamedHostileFromAnEggOrSpawnerIsStillStoppedButAnotherPluginsCreatureIsNot() {
        Facts namedHostile = new Facts(true, false, true, false);
        for (String reason : MobGuard.BLOCKED_SPAWNS) {
            assertEquals(Verdict.BLOCK, MobGuard.spawn(reason, namedHostile), reason);
            assertEquals(Verdict.LEAVE, MobGuard.spawn(reason, PLUGINS), reason);
        }
    }

    @Test
    void anyOtherWayOfSpawningAPeacefulMobIsLeftAloneAndLogged() {
        for (String reason : List.of("CUSTOM", "COMMAND", "DEFAULT", "SHOULDER_ENTITY", "BUCKET", "CURED", "SOMETHING_NEW")) {
            assertEquals(Verdict.LEAVE, MobGuard.spawn(reason, STRAY), reason);
        }
    }

    /** D371, D381: never a hostile mob in the cave, whether a command, another plugin or anything else makes it. */
    @Test
    void aHostileMobIsStoppedHoweverItIsMadeNamedOrNot() {
        for (String reason : everyReason()) {
            for (Facts hostile : List.of(HOSTILE, PLUGINS_HOSTILE, NAMED_HOSTILE, new Facts(true, true, true, true))) {
                assertEquals(Verdict.BLOCK, MobGuard.spawn(reason, hostile), reason + " " + hostile);
            }
        }
    }

    /** The only hostile mobs let in are the server's chosen ones: MobSquad's critters and NPCs, by default. */
    @Test
    void chosenHostileMobsAreLetIn() {
        for (String reason : everyReason()) {
            assertNotEquals(Verdict.BLOCK, MobGuard.spawn(reason, CRITTER), reason);
            assertNotEquals(Verdict.BLOCK, MobGuard.spawn(reason, NPC), reason);
        }
        assertEquals(Verdict.LEAVE, MobGuard.arrival(CRITTER));
        assertEquals(Verdict.LEAVE, MobGuard.arrival(NPC));
    }

    @Test
    void hostileMobsSentInFromAnotherWorldAreTurnedBackWhoeverSentThem() {
        for (Facts hostile : List.of(HOSTILE, PLUGINS_HOSTILE, NAMED_HOSTILE)) assertEquals(Verdict.BLOCK, MobGuard.arrival(hostile), hostile.toString());
    }

    /** The default config names MobSquad and Citizens, and an older config without the line gets the same. */
    @Test
    void theDefaultChosenPluginsAreMobSquadAndCitizens() throws java.io.IOException {
        var config = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
            java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("src/main/resources/config.yml")));
        assertEquals(List.of("mobsquad", "citizens"), config.getStringList("cave.hostile-mobs-from"));
        assertTrue(config.getBoolean("cave.harm-free"));
    }

    /** A typo in the list would silently let that kind of spawn through. */
    @Test
    void everyBlockedReasonIsOneTheServerHas() {
        List<String> real = java.util.Arrays.stream(SpawnReason.values()).map(Enum::name).toList();
        for (String reason : MobGuard.BLOCKED_SPAWNS) assertTrue(real.contains(reason), reason);
    }

    @Test
    void arrivalsAreTurnedBackUnlessTheyBelongToAnotherPlugin() {
        for (Facts f : List.of(HOSTILE, STRAY, PET, NAMED, PLUGINS_HOSTILE)) assertEquals(Verdict.BLOCK, MobGuard.arrival(f), f.toString());
        assertEquals(Verdict.LEAVE, MobGuard.arrival(PLUGINS));
    }

    /** The guard's promise: it only ever cancels. Nothing in it can remove, kill, hurt or move anything. */
    @Test
    void theGuardHasNoWayToRemoveKillOrMoveAnything() throws java.io.IOException {
        String source = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/com/extantape/waycave/MobGuard.java"));
        for (String call : List.of(".remove(", ".damage(", ".setHealth(", ".teleport", "teleportAsync", "setDifficulty", ".setTo(")) {
            assertFalse(source.contains(call), call);
        }
    }
}
