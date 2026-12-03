package com.extantape.waycave.rebuild;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The cave backup: it reads back exactly, and any damaged or swapped file is refused before a block moves. */
class SnapshotTest {
    @TempDir File dir;

    /** A small made-up world: stone with a few kinds of block, keyed by position. */
    static Snapshot.Reader world(Map<String, String> changes) {
        return (x, y, z) -> {
            String k = x + "," + y + "," + z;
            if (changes.containsKey(k)) return changes.get(k);
            return y < 66 ? "minecraft:stone" : ((x + z) % 7 == 0 ? "minecraft:moss_block" : "minecraft:air");
        };
    }

    static Snapshot box() { return Snapshot.take("waycave", -5, 60, 10, 12, 9, 8, world(Map.of())); }

    @Test
    void writesReadsBackAndMatches() throws IOException {
        Snapshot s = box();
        File f = new File(dir, "cave.snap");
        String sha = s.write(f);
        assertFalse(new File(dir, "cave.snap.tmp").exists(), "the temporary file is gone");
        Snapshot back = Snapshot.load(f, sha);
        assertTrue(back.sameAs(s));
        assertEquals(0, back.differences(world(Map.of())));
    }

    @Test
    void countsEveryChangedBlock() {
        Snapshot s = box();
        Map<String, String> changed = new HashMap<>();
        changed.put("-5,60,10", "minecraft:air");
        changed.put("6,68,17", "minecraft:glowstone");
        assertEquals(2, s.differences(world(changed)));
    }

    @Test
    void refusesAChangedFile() throws IOException {
        File f = new File(dir, "cave.snap");
        String sha = box().write(f);
        byte[] b = Files.readAllBytes(f.toPath());
        b[b.length / 2] ^= 1;
        Files.write(f.toPath(), b);
        IOException e = assertThrows(IOException.class, () -> Snapshot.load(f, sha));
        assertTrue(e.getMessage().contains("checksum differs"));
    }

    @Test
    void refusesAFileSwappedForAnotherBackup() throws IOException {
        File f = new File(dir, "cave.snap");
        String sha = box().write(f);
        Snapshot.take("waycave", 0, 60, 0, 4, 4, 4, world(Map.of())).write(f);
        assertThrows(IOException.class, () -> Snapshot.load(f, sha));
    }

    @Test
    void refusesWithoutAChecksumOrAFile() throws IOException {
        File f = new File(dir, "cave.snap");
        box().write(f);
        assertTrue(assertThrows(IOException.class, () -> Snapshot.load(f, null)).getMessage().contains("no checksum"));
        assertTrue(assertThrows(IOException.class, () -> Snapshot.load(f, " ")).getMessage().contains("no checksum"));
        assertTrue(assertThrows(IOException.class, () -> Snapshot.load(new File(dir, "gone.snap"), "ab")).getMessage().contains("missing"));
    }

    @Test
    void refusesACutShortBackup() throws IOException {
        byte[] whole = box().encode();
        byte[] raw = gunzip(whole);
        byte[] cut = gzip(java.util.Arrays.copyOf(raw, raw.length - 10));
        IOException e = assertThrows(IOException.class, () -> Snapshot.decode(cut));
        assertTrue(e.getMessage().contains("cut short"), e.getMessage());
    }

    @Test
    void refusesExtraDataAfterTheBox() throws IOException {
        byte[] raw = gunzip(box().encode());
        byte[] more = java.util.Arrays.copyOf(raw, raw.length + 2);
        IOException e = assertThrows(IOException.class, () -> Snapshot.decode(gzip(more)));
        assertTrue(e.getMessage().contains("more in it"), e.getMessage());
    }

    @Test
    void refusesABlockItDoesntList() throws IOException {
        byte[] bad = handMade(2, 1, 1, new String[] {"minecraft:stone"}, new short[] {0, 5});
        assertTrue(assertThrows(IOException.class, () -> Snapshot.decode(bad)).getMessage().contains("doesn't list"));
    }

    @Test
    void refusesAnImpossibleBoxOrList() throws IOException {
        assertTrue(assertThrows(IOException.class, () -> Snapshot.decode(handMade(0, 1, 1, new String[] {"a"}, new short[0])))
            .getMessage().contains("box can't be right"));
        assertTrue(assertThrows(IOException.class, () -> Snapshot.decode(handMade(1000, 1000, 1000, new String[] {"a"}, new short[0])))
            .getMessage().contains("box can't be right"));
        assertTrue(assertThrows(IOException.class, () -> Snapshot.decode(handMade(1, 1, 1, new String[0], new short[] {0})))
            .getMessage().contains("block list"));
    }

    @Test
    void refusesSomethingElse() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) { out.writeUTF("SOMETHING-ELSE"); }
        assertTrue(assertThrows(IOException.class, () -> Snapshot.decode(bytes.toByteArray())).getMessage().contains("not a Waycave snapshot"));
        assertThrows(IOException.class, () -> Snapshot.decode(new byte[] {1, 2, 3}));
    }

    @Test
    void wontTakeAnEmptyOrHugeBoxOrAnUnreadableBlock() {
        assertThrows(IllegalArgumentException.class, () -> Snapshot.take("w", 0, 0, 0, 0, 1, 1, world(Map.of())));
        assertThrows(IllegalArgumentException.class, () -> Snapshot.take("w", 0, 0, 0, 1000, 1000, 1000, world(Map.of())));
        assertThrows(IllegalArgumentException.class, () -> Snapshot.take("w", 0, 0, 0, 2, 2, 2, (x, y, z) -> x == 1 ? null : "minecraft:stone"));
    }

    static byte[] handMade(int w, int h, int d, String[] kinds, short[] cells) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(raw)) {
            out.writeUTF(Snapshot.MAGIC);
            out.writeUTF("waycave");
            for (int v : new int[] {0, 0, 0, w, h, d}) out.writeInt(v);
            out.writeInt(kinds.length);
            for (String k : kinds) out.writeUTF(k);
            for (short c : cells) out.writeShort(c);
        }
        return gzip(raw.toByteArray());
    }

    static byte[] gzip(byte[] raw) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(b)) { g.write(raw); }
        return b.toByteArray();
    }

    static byte[] gunzip(byte[] z) throws IOException {
        try (var in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(z))) { return in.readAllBytes(); }
    }
}
