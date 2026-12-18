package com.extantape.waycave;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * What changed in Multiverse since the station last looked (K1179): worlds that came, worlds that went and worlds that
 * moved to another inventory group. Plain Java, so the wording can be tested without a server.
 */
final class StationChanges {
    private StationChanges() {}

    /** The group a world is in, by world name, for the worlds the station lays gates out for. */
    static String describe(Map<String, String> before, Map<String, String> now) {
        List<String> added = new ArrayList<>();
        List<String> gone = new ArrayList<>();
        List<String> moved = new ArrayList<>();
        for (String world : new TreeSet<>(now.keySet())) {
            if (!before.containsKey(world)) added.add(world + " (group " + now.get(world) + ")");
            else if (!before.get(world).equals(now.get(world))) {
                moved.add(world + " moved from group " + before.get(world) + " to " + now.get(world));
            }
        }
        for (String world : new TreeSet<>(before.keySet())) if (!now.containsKey(world)) gone.add(world);
        List<String> parts = new ArrayList<>();
        if (!added.isEmpty()) parts.add("new: " + String.join(", ", added));
        if (!gone.isEmpty()) parts.add("gone: " + String.join(", ", gone));
        parts.addAll(moved);
        return String.join("; ", parts);
    }
}
