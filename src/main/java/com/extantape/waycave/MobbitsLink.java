package com.extantape.waycave;

import java.lang.reflect.Method;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Waycave's line to Mobbits, for flat worlds (owner, 2026-12-07: "no Mobbits allowed, either to come out or follow in").
 * Through Mobbits' own API it keeps Mobbits off in each flat world, so no Mobbit is sent out there, and it sends a
 * player's Mobbits home as they go into one.
 *
 * <p>Mobbits is found by name and called by reflection, like Wayport, so Waycave builds and runs without it, and Mobbits
 * runs without Waycave. Without Mobbits, or with one too old for these calls, this does nothing, and the flat worlds
 * still never let a mob in: {@link FlatWorlds} refuses every spawn and arrival there, a Mobbit's included.
 */
final class MobbitsLink {
    static final String PLUGIN = "Mobbits", SERVICE = "com.extantape.mobbits.api.MobbitsApi";
    /** The API version this was written for: 3 has hasMobbitOut, sendHome and keepOff (Mobbits 0.14.0). */
    static final int NEEDS_VERSION = 3;

    /** A Mobbits API that has been checked: new enough, and with the three calls Waycave makes. */
    record Api(Object provider, Method hasMobbitOut, Method sendHome, Method keepOff) {
        static Api bind(Class<?> type, Object provider) {
            if (type == null || provider == null || !type.isInstance(provider)) return null;
            try {
                Object version = type.getMethod("version").invoke(provider);
                if (!(version instanceof Integer v) || v < NEEDS_VERSION) return null;
                Method out = type.getMethod("hasMobbitOut", Player.class), home = type.getMethod("sendHome", Player.class),
                    off = type.getMethod("keepOff", String.class);
                if (out.getReturnType() != boolean.class) return null;
                return new Api(provider, out, home, off);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                return null;
            }
        }

        /** True only when Mobbits says plainly that this player has a Mobbit out. */
        boolean hasMobbitOut(Player player) {
            try {
                return Boolean.TRUE.equals(hasMobbitOut.invoke(provider, player));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                return false;
            }
        }

        boolean sendHome(Player player) {
            try {
                sendHome.invoke(provider, player);
                return true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                return false;
            }
        }

        boolean keepOff(String world) {
            try {
                keepOff.invoke(provider, world);
                return true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                return false;
            }
        }
    }

    record Registered(Class<?> type, Object provider) {}

    private final Supplier<Registered> lookup;

    MobbitsLink() {
        this(MobbitsLink::registeredNow);
    }

    MobbitsLink(Supplier<Registered> lookup) {
        this.lookup = lookup;
    }

    /** Mobbits' API as it is right now, or null. Looked up each time, so a Mobbits that loads late or reloads is found. */
    Api api() {
        Registered r;
        try {
            r = lookup.get();
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
        return r == null ? null : Api.bind(r.type(), r.provider());
    }

    private static Registered registeredNow() {
        var plugin = Bukkit.getPluginManager().getPlugin(PLUGIN);
        if (plugin == null || !plugin.isEnabled()) return null;
        for (Class<?> type : Bukkit.getServicesManager().getKnownServices()) {
            if (!type.getName().equals(SERVICE)) continue;
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(type);
            if (rsp == null || rsp.getPlugin() != plugin) return null;
            return new Registered(type, rsp.getProvider());
        }
        return null;
    }
}
