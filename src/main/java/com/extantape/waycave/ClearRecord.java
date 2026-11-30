package com.extantape.waycave;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * What /gate clearview changed, so it can be put back: for each block, what was there before the first change and what
 * was put there last. Saved before any block is touched. It belongs to one build of one cave; once the cave is built
 * again it no longer applies.
 */
final class ClearRecord {
    record Change(String before, String after) {}

    final String world, built;
    /** Keyed by "x y z" in world coordinates, in the order first changed. */
    final Map<String, Change> changes = new LinkedHashMap<>();

    ClearRecord(String world, String built) {
        this.world = world;
        this.built = built;
    }

    /** Adds one change. A block changed twice keeps what was there first. Back to that, and it's forgotten. */
    void add(int x, int y, int z, String before, String after) {
        String key = x + " " + y + " " + z;
        Change had = changes.get(key);
        String first = had == null ? before : had.before();
        if (first.equals(after)) changes.remove(key);
        else changes.put(key, new Change(first, after));
    }

    /** Whether this record is for this world as it's built now. */
    boolean fits(String worldName, String builtMarker) {
        return world.equals(worldName) && built.equals(builtMarker);
    }

    void save(File file) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        y.set("world", world);
        y.set("built", built);
        List<String> lines = new ArrayList<>();
        changes.forEach((at, c) -> lines.add(at + "|" + c.before() + "|" + c.after()));
        y.set("changes", lines);
        GateStore.writeAtomically(file, y.saveToString());
    }

    /** Null when there's no file. A file that can't be read throws, so it's never treated as empty and written over. */
    static ClearRecord load(File file) throws IOException {
        if (!file.exists()) return null;
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(file);
        } catch (InvalidConfigurationException e) {
            throw new IOException(file.getName() + " can't be read: " + e.getMessage(), e);
        }
        String world = y.getString("world"), built = y.getString("built");
        if (world == null || built == null) throw new IOException(file.getName() + " has no world or build");
        ClearRecord record = new ClearRecord(world, built);
        for (String line : y.getStringList("changes")) {
            String[] part = line.split("\\|", -1);
            if (part.length != 3 || part[0].split(" ").length != 3) throw new IOException(file.getName() + " has a line that can't be read: " + line);
            record.changes.put(part[0], new Change(part[1], part[2]));
        }
        return record;
    }
}
