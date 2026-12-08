package com.extantape.waycave;

import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Which worlds are flat worlds, kept for building (owner, 2026-12-07: "in all flatlands, there should be zero mobs and
 * nothing other than the Waygate"). A world counts when a pattern in flat-worlds.worlds covers it. The cave's own
 * world never counts, even though it's flat underneath, because the cave has rules of its own.
 *
 * <p>{@link FlatWorlds} reads only this, so the flat worlds stay mob-free when the rest of config.yml can't be used.
 */
record FlatRules(List<String> patterns, String caveWorld) {
    /** The shipped default: every world whose name ends in flatlands. */
    static final List<String> DEFAULT_PATTERNS = List.of("*flatlands");

    FlatRules {
        patterns = List.copyOf(patterns);
    }

    static FlatRules of(Settings settings) {
        return new FlatRules(settings.flatWorlds, settings.stationWorld);
    }

    /**
     * For a config.yml that couldn't be used. Never throws. The patterns are still read if they can be, and the shipped
     * default is used if not, so a broken file never lets mobs into a flat world.
     */
    static FlatRules failClosed(ConfigurationSection config, String caveWorld) {
        List<String> patterns = DEFAULT_PATTERNS;
        try {
            if (config != null && config.isList("flat-worlds.worlds")) {
                List<String> named = config.getStringList("flat-worlds.worlds").stream().map(String::trim).filter(w -> !w.isEmpty()).toList();
                if (!named.isEmpty()) patterns = named;
            }
        } catch (RuntimeException ignored) {
            // The default patterns are the best guess left.
        }
        return new FlatRules(patterns, caveWorld);
    }

    /** Is this world a flat world? */
    boolean covers(String world) {
        if (world == null || world.equals(caveWorld)) return false;
        return Settings.matchesAny(patterns, world);
    }
}
