package com.extantape.waycave;

import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * What the cave's guards need to keep it safe (D371, D381): which world is the cave, whether it's harm-free, and whose
 * hostile mobs the server chose to have there. {@link CaveHaven} and {@link MobGuard} read only this, so they keep
 * working when the rest of config.yml can't be used.
 *
 * <p>If config.yml has a problem, Waycave stays off apart from these guards, and they fail closed: the cave is
 * harm-free whatever the file says, and every hostile mob is kept out, MobSquad's and NPCs included. Only the cave's
 * world name is still read from the file, because nothing else says which world the cave is.
 */
record CaveSafety(String world, boolean harmFree, Set<String> hostileMobsFrom) {
    static final String DEFAULT_WORLD = "waycave";

    static CaveSafety of(Settings settings) {
        return new CaveSafety(settings.stationWorld, settings.harmFree, settings.hostileMobsFrom);
    }

    /** For a config.yml that couldn't be used. Never throws. */
    static CaveSafety failClosed(ConfigurationSection config) {
        String world = DEFAULT_WORLD;
        try {
            String named = config == null ? null : config.getString("cave.world");
            if (named != null && !named.isBlank()) world = named.trim();
        } catch (RuntimeException ignored) {
            // The default name is the best guess left.
        }
        return new CaveSafety(world, true, Set.of());
    }
}
