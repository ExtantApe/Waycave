package com.extantape.waycave.rebuild;

import static org.junit.jupiter.api.Assertions.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** cave.yml's record of a rebuild reads back exactly, and anything missing or malformed makes it unreadable. */
class SeededTest {
    static final String SHA = "a".repeat(64);

    static Seeded.Cave cave() {
        Seeded.Backup b = new Seeded.Backup("20261202-120000", SHA, "b".repeat(64), "c".repeat(64), new BoxCheck.Box(-100, 20, -80, 120, 110, 90));
        Map<String, Seeded.Place> places = new LinkedHashMap<>();
        places.put("station-alpha", new Seeded.Place("survival", 10, 64, -3, 'N'));
        places.put("wayport", new Seeded.Place("wayport", -4, 65, 8, 'E'));
        return new Seeded.Cave(20261129L, "waywillow", new BoxCheck.Box(-88, 30, -62, 87, 119, 61), new double[] {0.5, 64, 0.5, 180f}, places, b);
    }

    /** As cave.yml would hold it: written out as YAML and read back in. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> throughYaml(Map<String, Object> m) {
        Yaml y = new Yaml();
        return (Map<String, Object>) y.load(y.dump(m));
    }

    @Test
    void readsBackExactlyThroughYaml() {
        Seeded.Cave c = cave();
        Seeded.Cave back = Seeded.cave(throughYaml(Seeded.toMap(c)));
        assertEquals(c.seed(), back.seed());
        assertEquals(c.look(), back.look());
        assertEquals(c.box(), back.box());
        assertArrayEquals(c.spawn(), back.spawn());
        assertEquals(c.places(), back.places());
        assertEquals(c.backup(), back.backup());
        assertEquals(c.backup(), Seeded.backup(throughYaml(Seeded.toMap(c.backup()))));
    }

    @Test
    void refusesAnyMissingPart() {
        for (String key : List.of("seed", "look", "box", "spawn", "gates", "backup")) {
            Map<String, Object> m = throughYaml(Seeded.toMap(cave()));
            m.remove(key);
            assertThrows(IllegalArgumentException.class, () -> Seeded.cave(m), key);
        }
        for (String key : List.of("folder", "snapshot-sha256", "gates-sha256", "cave-sha256", "box")) {
            Map<String, Object> m = throughYaml(Seeded.toMap(cave().backup()));
            m.remove(key);
            assertThrows(IllegalArgumentException.class, () -> Seeded.backup(m), key);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void refusesMalformedParts() {
        Map<String, Object> m = throughYaml(Seeded.toMap(cave()));
        ((Map<String, Object>) m.get("gates")).put("station-alpha", "10 64 -3 Q survival");
        assertThrows(IllegalArgumentException.class, () -> Seeded.cave(m), "a facing that isn't N, S, E or W");

        Map<String, Object> m2 = throughYaml(Seeded.toMap(cave()));
        ((Map<String, Object>) m2.get("gates")).put("station-alpha", "10 64.5 -3 N survival");
        assertThrows(IllegalArgumentException.class, () -> Seeded.cave(m2), "a place that isn't whole numbers");

        Map<String, Object> m3 = throughYaml(Seeded.toMap(cave()));
        m3.put("seed", 1.5);
        assertThrows(IllegalArgumentException.class, () -> Seeded.cave(m3), "a seed that isn't whole");

        Map<String, Object> m4 = throughYaml(Seeded.toMap(cave()));
        m4.put("box", List.of(1, 2, 3, 0, 5, 6));
        assertThrows(IllegalArgumentException.class, () -> Seeded.cave(m4), "a box turned inside out");

        Map<String, Object> m5 = throughYaml(Seeded.toMap(cave()));
        ((Map<String, Object>) m5.get("backup")).put("snapshot-sha256", "not-a-sha");
        assertThrows(IllegalArgumentException.class, () -> Seeded.cave(m5), "a checksum that isn't SHA-256");

        Map<String, Object> m6 = throughYaml(Seeded.toMap(cave()));
        ((Map<String, Object>) m6.get("backup")).put("folder", "../../world");
        assertThrows(IllegalArgumentException.class, () -> Seeded.cave(m6), "a folder name that climbs out");

        Map<String, Object> m7 = throughYaml(Seeded.toMap(cave()));
        m7.put("spawn", List.of(0.5, 64, 0.5));
        assertThrows(IllegalArgumentException.class, () -> Seeded.cave(m7), "a spawn with no yaw");
    }
}
