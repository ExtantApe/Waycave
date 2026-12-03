package com.extantape.waycave.rebuild;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Every block in a box of one world, as it was, so the box can be put back exactly. Written as one gzip file with a
 * short header, and only counted as a backup once it has been read back from disk and matches what was taken, block for
 * block. A file that can't be read, or whose SHA-256 differs from the one recorded when it was written, is never used.
 */
public final class Snapshot {
    /** Reads one block's full data string (as BlockData#getAsString gives it) at world coordinates. */
    public interface Reader { String get(int x, int y, int z); }

    static final String MAGIC = "WAYCAVE-SNAPSHOT-1";
    /** Plenty for a cave; a bigger box is a mistake, not a backup. */
    public static final long MAX_CELLS = 40_000_000L;

    public final String world;
    public final int x0, y0, z0, w, h, d;
    private final List<String> kinds;
    private final short[] cells;

    private Snapshot(String world, int x0, int y0, int z0, int w, int h, int d, List<String> kinds, short[] cells) {
        this.world = world;
        this.x0 = x0; this.y0 = y0; this.z0 = z0;
        this.w = w; this.h = h; this.d = d;
        this.kinds = kinds;
        this.cells = cells;
    }

    public long size() { return (long) w * h * d; }

    /** Block i in the order a snapshot stores them: x fastest, then z, then y. */
    public int xOf(long i) { return x0 + (int) (i % w); }
    public int zOf(long i) { return z0 + (int) ((i / w) % d); }
    public int yOf(long i) { return y0 + (int) (i / ((long) w * d)); }
    public String at(long i) { return kinds.get(cells[(int) i]); }

    /** The block at a spot in the world, or null outside the box. */
    public String get(int x, int y, int z) {
        int dx = x - x0, dy = y - y0, dz = z - z0;
        if (dx < 0 || dy < 0 || dz < 0 || dx >= w || dy >= h || dz >= d) return null;
        return kinds.get(cells[(dy * d + dz) * w + dx]);
    }

    /** Reads every block in the box. Throws if the box is empty or too big to be a cave. */
    public static Snapshot take(String world, int x0, int y0, int z0, int w, int h, int d, Reader r) {
        if (w <= 0 || h <= 0 || d <= 0) throw new IllegalArgumentException("the box is empty");
        if ((long) w * h * d > MAX_CELLS) throw new IllegalArgumentException("the box is " + ((long) w * h * d) + " blocks, more than a cave needs");
        List<String> kinds = new ArrayList<>();
        Map<String, Short> index = new HashMap<>();
        short[] cells = new short[w * h * d];
        int i = 0;
        for (int y = 0; y < h; y++) for (int z = 0; z < d; z++) for (int x = 0; x < w; x++) {
            String b = r.get(x0 + x, y0 + y, z0 + z);
            if (b == null) throw new IllegalArgumentException("no block could be read at " + (x0 + x) + " " + (y0 + y) + " " + (z0 + z));
            Short k = index.get(b);
            if (k == null) {
                if (kinds.size() >= Short.MAX_VALUE) throw new IllegalArgumentException("too many kinds of block");
                k = (short) kinds.size();
                kinds.add(b);
                index.put(b, k);
            }
            cells[i++] = k;
        }
        return new Snapshot(world, x0, y0, z0, w, h, d, kinds, cells);
    }

    /** How many blocks differ from what the reader sees now. Zero means the box is exactly as it was taken. */
    public long differences(Reader r) {
        long n = 0;
        for (long i = 0; i < size(); i++) if (!at(i).equals(r.get(xOf(i), yOf(i), zOf(i)))) n++;
        return n;
    }

    /** Whether two snapshots hold the same box with the same blocks. */
    public boolean sameAs(Snapshot o) {
        if (!world.equals(o.world) || x0 != o.x0 || y0 != o.y0 || z0 != o.z0 || w != o.w || h != o.h || d != o.d) return false;
        for (long i = 0; i < size(); i++) if (!at(i).equals(o.at(i))) return false;
        return true;
    }

    public byte[] encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeUTF(MAGIC);
            out.writeUTF(world);
            for (int v : new int[] {x0, y0, z0, w, h, d}) out.writeInt(v);
            out.writeInt(kinds.size());
            for (String k : kinds) out.writeUTF(k);
            for (short c : cells) out.writeShort(c);
        }
        return bytes.toByteArray();
    }

    public static Snapshot decode(byte[] data) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(data)))) {
            if (!MAGIC.equals(in.readUTF())) throw new IOException("not a Waycave snapshot");
            String world = in.readUTF();
            int x0 = in.readInt(), y0 = in.readInt(), z0 = in.readInt(), w = in.readInt(), h = in.readInt(), d = in.readInt();
            if (w <= 0 || h <= 0 || d <= 0 || (long) w * h * d > MAX_CELLS) throw new IOException("the snapshot's box can't be right: " + w + " " + h + " " + d);
            int n = in.readInt();
            if (n <= 0 || n > Short.MAX_VALUE) throw new IOException("the snapshot's block list can't be right: " + n);
            List<String> kinds = new ArrayList<>(n);
            for (int i = 0; i < n; i++) kinds.add(in.readUTF());
            short[] cells = new short[w * h * d];
            for (int i = 0; i < cells.length; i++) {
                short c = in.readShort();
                if (c < 0 || c >= n) throw new IOException("the snapshot names a block it doesn't list, at " + i);
                cells[i] = c;
            }
            if (in.read() != -1) throw new IOException("the snapshot has more in it than its box");
            return new Snapshot(world, x0, y0, z0, w, h, d, kinds, cells);
        } catch (EOFException e) {
            throw new IOException("the snapshot is cut short", e);
        }
    }

    public static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Writes the snapshot next to its final place, flushes it to disk, reads it back and checks it, and only then moves
     * it into place. Returns the file's SHA-256. Throws, leaving no file at target, if anything differs.
     */
    public String write(File target) throws IOException {
        byte[] data = encode();
        String sha = sha256(data);
        File parent = target.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("can't make " + parent);
        File tmp = new File(parent, target.getName() + ".tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(data);
                out.getFD().sync();
            }
            byte[] back = Files.readAllBytes(tmp.toPath());
            if (!Arrays.equals(back, data) || !sha.equals(sha256(back))) throw new IOException("the backup read back differently from what was written");
            if (!decode(back).sameAs(this)) throw new IOException("the backup read back holds different blocks");
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return sha;
        } finally {
            Files.deleteIfExists(tmp.toPath());
        }
    }

    /** Reads a snapshot and refuses it unless its SHA-256 is the one recorded when it was written. */
    public static Snapshot load(File file, String sha) throws IOException {
        if (sha == null || sha.isBlank()) throw new IOException("no checksum is recorded for " + file.getName());
        if (!file.isFile()) throw new IOException(file.getName() + " is missing");
        byte[] data = Files.readAllBytes(file.toPath());
        String got = sha256(data);
        if (!got.equals(sha)) throw new IOException(file.getName() + " has changed since it was written (checksum differs)");
        return decode(data);
    }
}
