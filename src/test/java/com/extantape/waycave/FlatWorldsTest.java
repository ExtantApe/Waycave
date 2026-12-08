package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/**
 * Flat worlds (owner, 2026-12-07): which worlds count, what ground the generator makes, which found mobs stay, and the
 * line to Mobbits failing closed. The live behaviour (spawns refused, Mobbits sent home) is in test/flatworlds.mjs.
 */
class FlatWorldsTest {
    @Test
    void theShippedPatternCoversEveryFlatlandsWorldAndNothingElse() {
        FlatRules r = new FlatRules(FlatRules.DEFAULT_PATTERNS, "waycave");
        for (String w : List.of("flatlands", "north_flatlands", "east_flatlands", "North_Flatlands")) assertTrue(r.covers(w), w);
        for (String w : List.of("creative", "meadow", "flatlands_nether", "world", "waycave")) assertFalse(r.covers(w), w);
        assertFalse(r.covers(null));
    }

    @Test
    void theCaveNeverCountsEvenWhenAPatternWouldCoverIt() {
        FlatRules r = new FlatRules(List.of("*"), "waycave");
        assertFalse(r.covers("waycave"));
        assertTrue(r.covers("anything"));
    }

    @Test
    void anEmptyListMeansNoFlatWorlds() {
        assertFalse(new FlatRules(List.of(), "waycave").covers("flatlands"));
    }

    @Test
    void aBrokenConfigStillKeepsTheFlatWorldsMobFree() {
        assertEquals(FlatRules.DEFAULT_PATTERNS, FlatRules.failClosed(null, "waycave").patterns());
        YamlConfiguration y = new YamlConfiguration();
        y.set("flat-worlds.worlds", "not a list");
        assertEquals(FlatRules.DEFAULT_PATTERNS, FlatRules.failClosed(y, "waycave").patterns());
        y.set("flat-worlds.worlds", List.of());
        assertEquals(FlatRules.DEFAULT_PATTERNS, FlatRules.failClosed(y, "waycave").patterns(), "an empty list in a broken file isn't trusted");
        y.set("flat-worlds.worlds", List.of(" build_* "));
        assertEquals(List.of("build_*"), FlatRules.failClosed(y, "waycave").patterns());
    }

    @Test
    void theShippedConfigListsFlatlandsAndTheMessagesAreThere() throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        try (var in = getClass().getResourceAsStream("/config.yml")) {
            y.loadFromString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        }
        assertEquals(List.of("*flatlands"), y.getStringList("flat-worlds.worlds"));
        assertFalse(y.getString("messages.flat-no-mobs", "").isBlank());
        assertFalse(y.getString("messages.flat-mobbits-home", "").isBlank());
        for (String k : List.of("flat-pet-with-you", "flat-pet-last-place", "flat-pet-respawn", "flat-pet-spawn")) {
            String m = y.getString("messages." + k, "");
            assertTrue(m.contains("<pet>") && m.contains("<from>") && m.contains("<to>"), k);
        }
    }

    @Test
    void theGroundIsBedrockThenDirtThenGrassAndAirAbove() {
        int min = -64;
        assertEquals(Material.BEDROCK, FlatGround.layerAt(-64, min));
        assertEquals(Material.DIRT, FlatGround.layerAt(-63, min));
        assertEquals(Material.DIRT, FlatGround.layerAt(-62, min));
        assertEquals(Material.GRASS_BLOCK, FlatGround.layerAt(-61, min));
        assertEquals(Material.AIR, FlatGround.layerAt(-60, min));
        assertEquals(Material.AIR, FlatGround.layerAt(100, min));
        assertEquals(-61, FlatGround.surface(min), "the same top as Minecraft's classic flat world");
    }

    @Test
    void theGeneratorMakesNothingButTheGround() {
        FlatGround g = new FlatGround();
        assertFalse(g.shouldGenerateStructures());
        assertFalse(g.shouldGenerateMobs());
        assertFalse(g.shouldGenerateDecorations());
        assertFalse(g.shouldGenerateCaves());
        assertFalse(g.shouldGenerateNoise());
    }

    private static final java.util.UUID OWNER = java.util.UUID.fromString("00000000-0000-0000-0000-000000000007");

    private static FlatFinds.Fate fate(boolean npc, boolean mobbit, boolean hostile, java.util.UUID owner, boolean owned, boolean named) {
        return FlatFinds.fate(new FlatFinds.Found(npc, mobbit, hostile, owner, owned, named));
    }

    @Test
    void aPetWithAKnownOwnerIsSentToThemAndNeverCleared() {
        assertEquals(FlatFinds.Fate.SEND_PET, fate(false, false, false, OWNER, true, false), "a tamed pet");
        assertEquals(FlatFinds.Fate.SEND_PET, fate(false, false, false, OWNER, true, true), "a tamed pet with a name");
    }

    @Test
    void aPetWhoseOwnerIsUnknownStaysAndIsNeverCleared() {
        assertEquals(FlatFinds.Fate.KEEP_PET, fate(false, false, false, null, false, true), "a named mob with no owner");
        assertEquals(FlatFinds.Fate.KEEP_PET, fate(false, false, false, null, true, false), "on a lead, trusting or liked: no owner Waycave trusts");
    }

    @Test
    void aNamedMobIsNeverDeletedEvenWhenHostile() {
        assertEquals(FlatFinds.Fate.KEEP_PET, fate(false, false, true, null, false, true), "a named zombie stays and is logged");
        assertEquals(FlatFinds.Fate.KEEP_PET, fate(false, false, true, null, true, true), "a named zombie on a lead");
    }

    @Test
    void mobsNobodyOwnsAndHostileOnesAreCleared() {
        assertEquals(FlatFinds.Fate.CLEAR, fate(false, false, false, null, false, false), "a wild animal");
        assertEquals(FlatFinds.Fate.CLEAR, fate(false, false, true, null, false, false), "a zombie with no name");
    }

    @Test
    void npcsStayAndMobbitsGoToTheWayhaven() {
        assertEquals(FlatFinds.Fate.KEEP_NPC, fate(true, false, true, null, false, true), "a Citizens NPC, even a zombie");
        assertEquals(FlatFinds.Fate.WAYHAVEN, fate(false, true, false, OWNER, true, true), "a Mobbit");
    }

    @Test
    void aPetGoesToTheFirstPlaceThatIsSafeNowInOrder() {
        org.bukkit.Location you = new org.bukkit.Location(null, 1, 64, 1), last = new org.bukkit.Location(null, 2, 64, 2),
            bed = new org.bukkit.Location(null, 3, 64, 3), spawn = new org.bukkit.Location(null, 4, 64, 4),
            nearSpawn = new org.bukkit.Location(null, 5, 65, 4);
        java.util.Map<FlatFinds.Place, org.bukkit.Location> all = new java.util.EnumMap<>(FlatFinds.Place.class);
        all.put(FlatFinds.Place.WITH_YOU, you); all.put(FlatFinds.Place.LAST, last);
        all.put(FlatFinds.Place.RESPAWN, bed); all.put(FlatFinds.Place.SPAWN, spawn);
        assertEquals(FlatFinds.Place.WITH_YOU, FlatFinds.choose(all, l -> l).place());
        assertEquals(FlatFinds.Place.LAST, FlatFinds.choose(all, l -> l == you ? null : l).place(), "owner standing somewhere unsafe");
        all.remove(FlatFinds.Place.LAST);
        assertEquals(FlatFinds.Place.RESPAWN, FlatFinds.choose(all, l -> l == you ? null : l).place(), "never seen this run");
        FlatFinds.Choice moved = FlatFinds.choose(all, l -> l == spawn ? nearSpawn : null);
        assertEquals(FlatFinds.Place.SPAWN, moved.place());
        assertSame(nearSpawn, moved.at(), "the safe spot found near the candidate is where it goes");
        assertNull(FlatFinds.choose(all, l -> null), "nowhere safe: the pet stays");
        assertNull(FlatFinds.choose(new java.util.EnumMap<>(FlatFinds.Place.class), l -> l));
    }

    @Test
    void aFailedMoveIsTriedAFewTimesThenLeft() {
        assertTrue(FlatFinds.tryAgain(1));
        assertTrue(FlatFinds.tryAgain(FlatFinds.MAX_TRIES - 1));
        assertFalse(FlatFinds.tryAgain(FlatFinds.MAX_TRIES), "capped, so it never spams");
        assertTrue(FlatFinds.MAX_TRIES >= 2 && FlatFinds.MAX_TRIES <= 5);
    }

    @Test
    void oneLineNeverHidesADifferentOne() {
        java.util.Map<String, Long> told = new java.util.HashMap<>();
        long now = 100_000;
        told.put("flat-no-mobs", now - 1000);
        assertTrue(FlatWorlds.due(told.get("flat-mobbits-home"), now), "the Mobbits line isn't held back by another line");
        assertFalse(FlatWorlds.due(told.get("flat-no-mobs"), now), "the same line within the gap is");
        assertTrue(FlatWorlds.due(now - FlatWorlds.MESSAGE_GAP_MS, now));
    }

    // Shaped like Mobbits' API (com.extantape.mobbits.api.MobbitsApi).
    public interface MobbitsShape {
        default int version() { return 3; }
        boolean hasMobbitOut(Player player);
        void sendHome(Player player);
        void keepOff(String worldName);
    }

    static final class Fake implements MobbitsShape {
        final int version;
        final boolean out;
        final List<String> calls = new ArrayList<>();
        Fake(int version, boolean out) { this.version = version; this.out = out; }
        @Override public int version() { return version; }
        @Override public boolean hasMobbitOut(Player player) { return out; }
        @Override public void sendHome(Player player) { calls.add("home"); }
        @Override public void keepOff(String worldName) { calls.add("off " + worldName); }
    }

    @Test
    void aVersionThreeMobbitsIsUsed() {
        Fake f = new Fake(3, true);
        MobbitsLink.Api api = new MobbitsLink(() -> new MobbitsLink.Registered(MobbitsShape.class, f)).api();
        assertNotNull(api);
        assertTrue(api.hasMobbitOut(null));
        assertTrue(api.sendHome(null));
        assertTrue(api.keepOff("flatlands"));
        assertEquals(List.of("home", "off flatlands"), f.calls);
    }

    @Test
    void anOlderOrMissingMobbitsIsLeftAlone() {
        assertNull(new MobbitsLink(() -> new MobbitsLink.Registered(MobbitsShape.class, new Fake(2, true))).api());
        assertNull(new MobbitsLink(() -> null).api());
        assertNull(new MobbitsLink(() -> { throw new IllegalStateException("not loaded"); }).api());
        assertNull(MobbitsLink.Api.bind(Runnable.class, (Runnable) () -> {}));
    }

    public interface Thrower extends MobbitsShape {}

    @Test
    void aMobbitsThatThrowsReadsAsNoMobbitsOut() {
        Thrower t = new Thrower() {
            @Override public boolean hasMobbitOut(Player p) { throw new IllegalStateException(); }
            @Override public void sendHome(Player p) { throw new IllegalStateException(); }
            @Override public void keepOff(String w) { throw new IllegalStateException(); }
        };
        MobbitsLink.Api api = MobbitsLink.Api.bind(Thrower.class, t);
        assertNotNull(api);
        assertFalse(api.hasMobbitOut(null));
        assertFalse(api.sendHome(null));
        assertFalse(api.keepOff("flatlands"));
    }
}
