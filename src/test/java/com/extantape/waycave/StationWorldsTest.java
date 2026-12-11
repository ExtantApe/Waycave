package com.extantape.waycave;

import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StationWorldsTest {
    private static final String ARENA = "mobbitmoshpit_arena";
    private static final List<String> NORMAL_WORLDS = List.of("survival", ARENA, "TARDIS_room");
    private static final Worlds WORLDS = (Worlds) Proxy.newProxyInstance(
        Worlds.class.getClassLoader(), new Class<?>[] {Worlds.class}, (proxy, method, args) -> switch (method.getName()) {
            case "managesWorlds" -> true;
            case "normalWorlds" -> NORMAL_WORLDS;
            case "known" -> NORMAL_WORLDS.contains(args[0]);
            default -> throw new UnsupportedOperationException(method.getName());
        });

    private static Settings oldSettings(String worlds) {
        var config = YamlConfiguration.loadConfiguration(new StringReader("""
            looks:
              default: {}
            cave:
              themes:
                stone: [stone]
            exclude-worlds: [TARDIS_*]
            """ + worlds));
        return new Settings(config, block -> null);
    }

    @Test void oldConfigSkipsTheArena() {
        assertEquals(List.of("survival"), Station.liveWorlds(oldSettings("worlds: {}\n"), WORLDS));
    }

    @Test void listingTheArenaOverridesTheExclusion() {
        assertEquals(List.of(ARENA, "survival"), Station.liveWorlds(oldSettings("worlds:\n  " + ARENA + ": {}\n"), WORLDS));
    }
}
