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

    @Test
    void foundMobsThatAreSomeonesStayAndWildOnesGo() {
        assertFalse(FlatWorlds.keepFound(new MobGuard.Facts(true, false, false, false, false)));
        assertFalse(FlatWorlds.keepFound(new MobGuard.Facts(false, false, false, false, false)));
        assertTrue(FlatWorlds.keepFound(new MobGuard.Facts(false, true, false, false, false)), "a pet");
        assertTrue(FlatWorlds.keepFound(new MobGuard.Facts(false, false, true, false, false)), "a named mob");
        assertTrue(FlatWorlds.keepFound(new MobGuard.Facts(false, false, false, true, false)), "another plugin's");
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
