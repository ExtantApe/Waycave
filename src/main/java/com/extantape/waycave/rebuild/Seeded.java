package com.extantape.waycave.rebuild;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What cave.yml records about a rebuild: the backup that undoes it (written before the first block moves, as the
 * journal) and, once the swap has passed its checks, the seeded cave that stands. Read strictly: anything missing or of
 * the wrong kind throws, which makes cave.yml unreadable, so nothing changes the cave until an admin looks.
 */
public final class Seeded {
    private Seeded() {}

    /**
     * The backup of the box covering both caves, and copies of gates.yml and cave.yml from just before the swap.
     *
     * @param folder the backup's folder name, under the plugin's rebuild-backups folder
     * @param box the box the snapshot covers, in world blocks
     */
    public record Backup(String folder, String snapshotSha, String gatesSha, String caveSha, BoxCheck.Box box) {
        public Backup {
            if (folder == null || !folder.matches("[0-9A-Za-z_-]{1,64}")) throw new IllegalArgumentException("the backup folder name isn't a plain name: " + folder);
            for (String sha : new String[] {snapshotSha, gatesSha, caveSha}) {
                if (sha == null || !sha.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("a backup checksum isn't a SHA-256: " + sha);
            }
            if (box == null) throw new IllegalArgumentException("the backup has no box");
        }
    }

    /** A gate's place in the world. Facing is N, S, E or W, as in {@link GateSites.Site}. */
    public record Place(String group, int x, int y, int z, char facing) {
        public Place {
            if ("NSEW".indexOf(facing) < 0) throw new IllegalArgumentException("a gate faces N, S, E or W, not " + facing);
            if (group == null) throw new IllegalArgumentException("a gate place has no group");
        }
    }

    /**
     * The seeded cave that stands.
     *
     * @param box where the new cave's plan stands, in world blocks
     * @param spawn x, y, z (feet, block centre) and yaw of the new spawn
     * @param places every gate's place, by gate id
     */
    public record Cave(long seed, String look, BoxCheck.Box box, double[] spawn, Map<String, Place> places, Backup backup) {
        public Cave {
            if (look == null || look.isBlank()) throw new IllegalArgumentException("the seeded cave has no look");
            if (box == null || backup == null) throw new IllegalArgumentException("the seeded cave is missing its box or backup");
            if (spawn == null || spawn.length != 4) throw new IllegalArgumentException("the seeded spawn needs x, y, z and yaw");
            places = Map.copyOf(places);
        }
    }

    // --- to and from cave.yml ---

    public static Map<String, Object> toMap(Backup b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("folder", b.folder());
        m.put("snapshot-sha256", b.snapshotSha());
        m.put("gates-sha256", b.gatesSha());
        m.put("cave-sha256", b.caveSha());
        m.put("box", boxList(b.box()));
        return m;
    }

    public static Map<String, Object> toMap(Cave c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("seed", c.seed());
        m.put("look", c.look());
        m.put("box", boxList(c.box()));
        m.put("spawn", List.of(c.spawn()[0], c.spawn()[1], c.spawn()[2], c.spawn()[3]));
        Map<String, Object> places = new LinkedHashMap<>();
        for (var e : new java.util.TreeMap<>(c.places()).entrySet()) {
            Place p = e.getValue();
            places.put(e.getKey(), p.x() + " " + p.y() + " " + p.z() + " " + p.facing() + " " + p.group());
        }
        m.put("gates", places);
        m.put("backup", toMap(c.backup()));
        return m;
    }

    public static Backup backup(Map<?, ?> m) {
        return new Backup(text(m, "folder"), text(m, "snapshot-sha256"), text(m, "gates-sha256"), text(m, "cave-sha256"), boxOf(m.get("box")));
    }

    public static Cave cave(Map<?, ?> m) {
        Object seed = m.get("seed");
        if (!(seed instanceof Number n) || seed instanceof Double || seed instanceof Float) throw new IllegalArgumentException("seeded.seed isn't a whole number");
        Object sp = m.get("spawn");
        if (!(sp instanceof List<?> l) || l.size() != 4) throw new IllegalArgumentException("seeded.spawn needs x, y, z and yaw");
        double[] spawn = new double[4];
        for (int i = 0; i < 4; i++) {
            if (!(l.get(i) instanceof Number v)) throw new IllegalArgumentException("seeded.spawn has something that isn't a number");
            spawn[i] = v.doubleValue();
        }
        Map<String, Place> places = new LinkedHashMap<>();
        for (var e : map(m, "gates").entrySet()) {
            String id = String.valueOf(e.getKey());
            if (!id.matches("[A-Za-z0-9_.:-]{1,80}")) throw new IllegalArgumentException("seeded.gates has a gate id that isn't plain: " + id);
            String[] parts = String.valueOf(e.getValue()).trim().split(" ");
            if (parts.length != 5 || parts[3].length() != 1) throw new IllegalArgumentException("seeded.gates." + id + " should read x y z facing group");
            try {
                places.put(id, new Place(parts[4], Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), parts[3].charAt(0)));
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("seeded.gates." + id + " has a place that isn't whole numbers");
            }
        }
        return new Cave(n.longValue(), text(m, "look"), boxOf(m.get("box")), spawn, places, backup(map(m, "backup")));
    }

    private static List<Integer> boxList(BoxCheck.Box b) {
        return List.of(b.x0(), b.y0(), b.z0(), b.x1(), b.y1(), b.z1());
    }

    private static BoxCheck.Box boxOf(Object o) {
        if (!(o instanceof List<?> l) || l.size() != 6) throw new IllegalArgumentException("a box needs six whole numbers");
        int[] v = new int[6];
        for (int i = 0; i < 6; i++) {
            if (!(l.get(i) instanceof Integer n)) throw new IllegalArgumentException("a box has something that isn't a whole number");
            v[i] = n;
        }
        return new BoxCheck.Box(v[0], v[1], v[2], v[3], v[4], v[5]);
    }

    private static String text(Map<?, ?> m, String key) {
        if (!(m.get(key) instanceof String s) || s.isBlank()) throw new IllegalArgumentException("seeded." + key + " is missing");
        return s;
    }

    private static Map<?, ?> map(Map<?, ?> m, String key) {
        if (!(m.get(key) instanceof Map<?, ?> v)) throw new IllegalArgumentException("seeded." + key + " is missing");
        return v;
    }
}
