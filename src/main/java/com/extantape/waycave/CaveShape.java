package com.extantape.waycave;

import com.extantape.waycave.CaveLayout.Chamber;
import com.extantape.waycave.CaveLayout.Plan;
import com.extantape.waycave.CaveLayout.Pt;
import com.extantape.waycave.CaveLayout.Socket;
import com.extantape.waycave.CaveLayout.Tunnel;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * A plan turned into columns: for each x and z, whether it's open, how high its floor is and how high its ceiling.
 * Pure, so the rules are tested without a server and the builder only has to copy it into blocks.
 *
 * <p>The floor is at one of two heights, so no step is ever more than one block. Floors are flat round every gate
 * socket, tunnel mouth and the start chamber's middle. Chambers have domed ceilings, tunnels are four blocks high.
 * Pools and groves are marked as blocked columns, kept away from every path the plan relies on.
 *
 * <p>Vines hang in uneven lengths, with bare stretches between, and never in a column of the {@link ClearZones}, so no
 * gate name or sign is behind one. Light is simulated here too: where the berries leave a walkable block below
 * {@link #MIN_LIGHT}, an invisible light block goes in.
 */
final class CaveShape {
    /** Column kinds. */
    static final byte SOLID = 0, WALK = 1, BLOCKED = 2, POOL = 3;
    /** The dimmest any walkable block is allowed to be (the design's floor, D194 notes). */
    static final int MIN_LIGHT = 9;
    static final int VINE_LIGHT = 14;
    private static final int PAD = 6;

    final Plan plan;
    final int minX, minZ, width, depth;
    private final byte[] kind;
    private final byte[] floor;
    private final byte[] top;
    /** Columns with a hanging vine: the top block of the column, down to this height above the floor. */
    private final byte[] vineBottom;
    /** The height of each column's invisible light block, or 0 for none. */
    private final byte[] fillLight;
    private final ClearZones zones;
    private final long[] noiseSeeds;

    CaveShape(Plan plan) {
        this(plan, 5);
    }

    /** boardDistance is how far south of the monument the Trails board stands, which is kept clear too. */
    CaveShape(Plan plan, double boardDistance) {
        this.plan = plan;
        zones = ClearZones.ofPlan(plan, boardDistance);
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Chamber c : plan.chambers()) {
            x0 = Math.min(x0, c.x() - c.radius());
            x1 = Math.max(x1, c.x() + c.radius());
            z0 = Math.min(z0, c.z() - c.radius());
            z1 = Math.max(z1, c.z() + c.radius());
        }
        for (Tunnel t : plan.tunnels()) {
            for (Pt p : t.points()) {
                x0 = Math.min(x0, (int) p.x() - 6);
                x1 = Math.max(x1, (int) p.x() + 6);
                z0 = Math.min(z0, (int) p.z() - 6);
                z1 = Math.max(z1, (int) p.z() + 6);
            }
        }
        minX = x0 - PAD;
        minZ = z0 - PAD;
        width = x1 - x0 + 2 * PAD + 1;
        depth = z1 - z0 + 2 * PAD + 1;
        kind = new byte[width * depth];
        floor = new byte[width * depth];
        top = new byte[width * depth];
        vineBottom = new byte[width * depth];
        fillLight = new byte[width * depth];
        long s = plan.seed();
        noiseSeeds = new long[] {s * 31 + 1, s * 31 + 2, s * 31 + 3, s * 31 + 4, s * 31 + 5};
        carve();
        furnish();
        trim();
        light();
    }

    // --- queries ---

    boolean inBounds(int x, int z) {
        return x >= minX && z >= minZ && x < minX + width && z < minZ + depth;
    }

    private int at(int x, int z) {
        return (x - minX) * depth + (z - minZ);
    }

    byte kindAt(int x, int z) {
        return inBounds(x, z) ? kind[at(x, z)] : SOLID;
    }

    boolean open(int x, int z) {
        return kindAt(x, z) != SOLID;
    }

    boolean walkable(int x, int z) {
        return kindAt(x, z) == WALK;
    }

    /** Feet height of the floor, 0 or 1 above the cave's base level. Only for open columns. */
    int floorAt(int x, int z) {
        return floor[at(x, z)];
    }

    /** Height of the top air block, above the base level. Only for open columns. */
    int topAt(int x, int z) {
        return top[at(x, z)];
    }

    /** Height of the lowest vine block in this column, above the base level, or -1 for none. */
    int vineBottomAt(int x, int z) {
        return inBounds(x, z) && vineBottom[at(x, z)] > 0 ? vineBottom[at(x, z)] : -1;
    }

    /** Height of this column's invisible light block, above the base level, or -1 for none. */
    int fillLightAt(int x, int z) {
        return inBounds(x, z) && fillLight[at(x, z)] > 0 ? fillLight[at(x, z)] : -1;
    }

    /** Whether the vine block at this height carries berries, which are what shine: about one in three. */
    boolean berryAt(int x, int y, int z) {
        return hash(noiseSeeds[4] + y * 7919L, x, z) % 3 == 0;
    }

    /** The columns kept free of anything that hangs. */
    ClearZones zones() {
        return zones;
    }

    /** The number of open columns. */
    int openCount() {
        int n = 0;
        for (byte k : kind) if (k != SOLID) n++;
        return n;
    }

    // --- carving ---

    private static double noise(long seed, double x, double z) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = lattice(seed, x0, z0), b = lattice(seed, x0 + 1, z0), c = lattice(seed, x0, z0 + 1), d = lattice(seed, x0 + 1, z0 + 1);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }

    private static double lattice(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return (h >>> 11) * (1.0 / (1L << 53));
    }

    private static int hash(long seed, int x, int z) {
        return (int) (lattice(seed, x, z) * 1_000_000);
    }

    private void carve() {
        int[] height = new int[width * depth];
        for (Chamber c : plan.chambers()) {
            int peak = c.kind() == CaveLayout.Kind.START ? 12 : Math.max(7, Math.min(11, 4 + c.radius() / 2));
            for (int x = c.x() - c.radius() - 4; x <= c.x() + c.radius() + 4; x++) {
                for (int z = c.z() - c.radius() - 4; z <= c.z() + c.radius() + 4; z++) {
                    double dd = Math.hypot(x - c.x(), z - c.z());
                    double wall = c.radius() + (noise(noiseSeeds[0], x / 4.5, z / 4.5) - 0.5) * 3.2;
                    if (dd >= wall) continue;
                    double t = Math.min(1.0, dd / c.radius());
                    int h = 4 + (int) Math.round((peak - 4) * (1 - t * t) + noise(noiseSeeds[1], x / 3.0, z / 3.0));
                    open(x, z, Math.max(4, h), height);
                }
            }
        }
        for (Tunnel t : plan.tunnels()) {
            for (int i = 0; i + 1 < t.points().size(); i++) {
                Pt a = t.points().get(i), b = t.points().get(i + 1);
                int bx0 = (int) Math.floor(Math.min(a.x(), b.x()) - t.radius() - 2), bx1 = (int) Math.ceil(Math.max(a.x(), b.x()) + t.radius() + 2);
                int bz0 = (int) Math.floor(Math.min(a.z(), b.z()) - t.radius() - 2), bz1 = (int) Math.ceil(Math.max(a.z(), b.z()) + t.radius() + 2);
                for (int x = bx0; x <= bx1; x++) {
                    for (int z = bz0; z <= bz1; z++) {
                        double limit = t.radius() + (noise(noiseSeeds[2], x / 3.5, z / 3.5) - 0.5) * 0.9;
                        if (distance(x, z, a, b) <= limit) open(x, z, 4 + (noise(noiseSeeds[1], x / 3.0, z / 3.0) > 0.7 ? 1 : 0), height);
                    }
                }
            }
        }
        // Alcoves: every gate socket has open, high, flat ground all round it, whatever the wall noise did.
        for (Socket s : plan.sockets()) {
            for (int x = s.x() - 5; x <= s.x() + 5; x++) {
                for (int z = s.z() - 5; z <= s.z() + 5; z++) {
                    if (Math.hypot(x - s.x(), z - s.z()) <= 5.0) open(x, z, 10, height);
                }
            }
        }
        // Floors: mostly level, with the odd one-block rise. Level where gates, doors and the monument need it.
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + depth; z++) {
                int i = at(x, z);
                if (kind[i] == SOLID) continue;
                boolean rise = noise(noiseSeeds[3], x / 5.0, z / 5.0) > 0.62 && !flatZone(x, z);
                floor[i] = (byte) (rise ? 1 : 0);
                top[i] = (byte) (floor[i] + height[i] - 1);
            }
        }
    }

    private void open(int x, int z, int h, int[] height) {
        if (!inBounds(x, z)) return;
        int i = at(x, z);
        kind[i] = WALK;
        height[i] = Math.max(height[i], h);
    }

    private static double distance(double px, double pz, Pt a, Pt b) {
        double dx = b.x() - a.x(), dz = b.z() - a.z(), len2 = dx * dx + dz * dz;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - a.x()) * dx + (pz - a.z()) * dz) / len2));
        return Math.hypot(px - (a.x() + dx * t), pz - (a.z() + dz * t));
    }

    /** Ground that stays level: round sockets and doors, and under the monument in the start chamber. */
    private boolean flatZone(int x, int z) {
        for (Socket s : plan.sockets()) if (Math.hypot(x - s.x(), z - s.z()) <= 6) return true;
        Chamber start = plan.start();
        if (Math.hypot(x - start.x(), z - start.z()) <= 7) return true;
        for (Chamber c : plan.chambers()) {
            for (int d = 0; d < c.doors(); d++) {
                Pt p = c.doorPoint(d);
                if (Math.hypot(x - p.x(), z - p.z()) <= 5) return true;
            }
        }
        return false;
    }

    /** Walkable pockets nobody can reach from the start (a bubble the wall noise left) are filled in, so no ground is cut off. */
    private void trim() {
        Chamber start = plan.start();
        Set<Long> reach = reachableFrom(start.x(), start.z());
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + depth; z++) {
                if (kind[at(x, z)] == WALK && !reach.contains(key(x, z))) kind[at(x, z)] = SOLID;
            }
        }
        // A pool or grove column with no walkable neighbour left is a hole in nothing: fill it too.
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + depth; z++) {
                byte k = kind[at(x, z)];
                if (k != BLOCKED && k != POOL) continue;
                boolean touches = walkable(x + 1, z) || walkable(x - 1, z) || walkable(x, z + 1) || walkable(x, z - 1);
                if (!touches) kind[at(x, z)] = SOLID;
            }
        }
    }

    // --- pools and groves ---

    /** Straight lines from a chamber's middle to its doors and sockets, which pools and groves stay off. */
    private List<Pt[]> spokes(Chamber c) {
        List<Pt[]> out = new ArrayList<>();
        Pt mid = new Pt(c.x(), c.z());
        for (int d = 0; d < c.doors(); d++) out.add(new Pt[] {mid, c.doorPoint(d)});
        for (Socket s : plan.socketsOf(c.id())) {
            out.add(new Pt[] {mid, new Pt(s.x(), s.z())});
            // The way in front of the gate, out to a few blocks past it.
            out.add(new Pt[] {new Pt(s.x(), s.z()), new Pt(s.x() + dx(s.facing()) * 4, s.z() + dz(s.facing()) * 4)});
        }
        return out;
    }

    static int dx(char facing) {
        return facing == 'E' ? 1 : facing == 'W' ? -1 : 0;
    }

    static int dz(char facing) {
        return facing == 'S' ? 1 : facing == 'N' ? -1 : 0;
    }

    private void furnish() {
        for (Chamber c : plan.chambers()) {
            if (c.feature() == CaveLayout.Feature.NONE) continue;
            List<Pt[]> spokes = spokes(c);
            // Blobs sit between the spokes, a little off the middle.
            int blobs = c.feature() == CaveLayout.Feature.POOL ? 1 : 3 + c.radius() / 6;
            for (int b = 0; b < blobs; b++) {
                double angle = c.baseAngle() + Math.PI / c.doors() + b * 2 * Math.PI / Math.max(blobs, 1) * 0.5 + (hash(noiseSeeds[4], c.id(), b) % 100) / 100.0;
                double reach = c.radius() * (0.35 + (hash(noiseSeeds[4], b, c.id()) % 30) / 100.0);
                double bx = c.x() + Math.cos(angle) * reach, bz = c.z() + Math.sin(angle) * reach;
                double radius = c.feature() == CaveLayout.Feature.POOL ? 2.6 : 1.2;
                byte what = c.feature() == CaveLayout.Feature.POOL ? POOL : BLOCKED;
                for (int x = (int) Math.floor(bx - radius - 1); x <= bx + radius + 1; x++) {
                    for (int z = (int) Math.floor(bz - radius - 1); z <= bz + radius + 1; z++) {
                        if (!inBounds(x, z) || kind[at(x, z)] != WALK || Math.hypot(x - bx, z - bz) > radius) continue;
                        if (nearSpoke(x, z, spokes, 2.6) || nearEdge(x, z) || nearSocket(x, z, 9)) continue;
                        if (Math.hypot(x - c.x(), z - c.z()) > c.radius() - 3) continue;
                        kind[at(x, z)] = what;
                        if (what == POOL) {
                            floor[at(x, z)] = 0;
                        }
                    }
                }
            }
        }
    }

    private boolean nearSpoke(int x, int z, List<Pt[]> spokes, double within) {
        for (Pt[] s : spokes) if (distance(x, z, s[0], s[1]) <= within) return true;
        return false;
    }

    /** Within two blocks of a wall, so a pool or grove never narrows a way to a width nobody can pass. */
    private boolean nearEdge(int x, int z) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (kindAt(x + dx, z + dz) == SOLID) return true;
        return false;
    }

    /** Within this many blocks of any gate place: a gate needs open, dry, plant-free ground round it. */
    private boolean nearSocket(int x, int z, double within) {
        for (Socket s : plan.sockets()) if (Math.hypot(x - s.x(), z - s.z()) < within) return true;
        return false;
    }

    // --- vines and light ---

    private void light() {
        vines();
        LightField field = field();
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + depth; z++) {
                int i = at(x, z);
                if (kind[i] != WALK) continue;
                int column = i;
                int[] added = field.fill(x - minX, floor[i], z - minZ, MIN_LIGHT,
                    (fx, fy, fz) -> fy <= top[column] && !(vineBottom[column] > 0 && fy >= vineBottom[column]));
                if (added != null) fillLight[i] = (byte) added[1];
            }
        }
    }

    /**
     * Where vines hang. Wide patches are left bare. Elsewhere there's a loose scatter, thicker near walls and under high
     * ceilings. A vine is anything from two blocks long to reaching three blocks
     * above the floor, so it never hangs in anyone's way.
     */
    private void vines() {
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + depth; z++) {
                if (!mayHang(x, z)) continue;
                int i = at(x, z);
                boolean clump = nearEdge(x, z) || top[i] - floor[i] >= 7;
                if (hash(noiseSeeds[3], x, z) % 100 < (clump ? CLUMP_PERCENT : OPEN_PERCENT)) hang(i, x, z);
            }
        }
    }

    /** How many columns in a hundred get a vine: near walls and under high ceilings, and elsewhere. */
    private static final int CLUMP_PERCENT = 65, OPEN_PERCENT = 35;

    /** Open, outside every clear zone, in a patch that isn't left bare, and with room above head height. */
    private boolean mayHang(int x, int z) {
        if (!inBounds(x, z) || kind[at(x, z)] == SOLID || zones.contains(x, z)) return false;
        return noise(noiseSeeds[0] + 99, x / 9.0, z / 9.0) >= 0.4 && top[at(x, z)] >= floor[at(x, z)] + 3;
    }

    private void hang(int i, int x, int z) {
        int lowest = floor[i] + 3;
        vineBottom[i] = (byte) Math.max(1, lowest + hash(noiseSeeds[1] + 17, x, z) % Math.max(1, top[i] - lowest)); // two blocks or more where there's room
    }

    private int heightOf() {
        int h = 0;
        for (int i = 0; i < top.length; i++) if (kind[i] != SOLID) h = Math.max(h, top[i]);
        return h + 2;
    }

    /** The cave's air as a light model, with the berries and any invisible lights placed so far shining. */
    private LightField field() {
        LightField field = new LightField(width, heightOf(), depth);
        for (int i = 0; i < kind.length; i++) {
            if (kind[i] == SOLID) continue;
            for (int y = floor[i]; y <= top[i]; y++) field.clear(i / depth, y, i % depth);
        }
        for (int i = 0; i < kind.length; i++) {
            if (kind[i] == SOLID) continue;
            int x = i / depth + minX, z = i % depth + minZ;
            if (vineBottom[i] > 0) {
                for (int y = vineBottom[i]; y <= top[i]; y++) if (berryAt(x, y, z)) field.shine(i / depth, y, i % depth, VINE_LIGHT);
            }
            if (fillLight[i] > 0) field.shine(i / depth, fillLight[i], i % depth, LightField.FILL_LEVEL);
        }
        return field;
    }

    /** The dimmest light level over every walkable block (feet and head), for tests and the build check. */
    int dimmest() {
        LightField field = field();
        int low = 99;
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + depth; z++) {
                if (kind[at(x, z)] != WALK) continue;
                low = Math.min(low, field.standing(x - minX, floor[at(x, z)], z - minZ));
            }
        }
        return low;
    }

    // --- walking ---

    /**
     * Can a person walk from (x0, z0) to (x1, z1)? Four-way steps over walkable columns, floors at most one block
     * apart, two blocks of headroom. Returns every walkable column reached, as a set of keys, from the first one.
     */
    Set<Long> reachableFrom(int x0, int z0) {
        Set<Long> seen = new TreeSet<>();
        if (!walkable(x0, z0)) return seen;
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[] {x0, z0});
        seen.add(key(x0, z0));
        int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            for (int[] s : steps) {
                int x = c[0] + s[0], z = c[1] + s[1];
                if (!walkable(x, z) || seen.contains(key(x, z)) || !passable(c[0], c[1], x, z)) continue;
                seen.add(key(x, z));
                queue.add(new int[] {x, z});
            }
        }
        return seen;
    }

    /** One step between two neighbouring walkable columns. */
    boolean passable(int x0, int z0, int x1, int z1) {
        int a = floor[at(x0, z0)], b = floor[at(x1, z1)];
        if (Math.abs(a - b) > 1) return false;
        int feet = Math.max(a, b);
        return top[at(x0, z0)] >= feet + 1 && top[at(x1, z1)] >= feet + 1;
    }

    static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    /** The column in front of a socket, two blocks out on the side people walk up to. */
    static int[] frontOf(Socket s) {
        return new int[] {s.x() + dx(s.facing()) * 2, s.z() + dz(s.facing()) * 2};
    }

    /**
     * Everything a person has to be able to reach from the start chamber's middle: every chamber's middle, every
     * tunnel's points and the front of every gate socket. Returns what can't be reached, in words. Empty is good.
     */
    List<String> unreachable() {
        List<String> problems = new ArrayList<>();
        Chamber start = plan.start();
        Set<Long> reach = reachableFrom(start.x(), start.z());
        if (reach.isEmpty()) return List.of("the start chamber's middle isn't walkable");
        for (Chamber c : plan.chambers()) {
            if (!reach.contains(key(c.x(), c.z()))) problems.add("chamber " + c.id() + " can't be reached");
            if (c.kind() != CaveLayout.Kind.START && c.feature() == CaveLayout.Feature.NONE) problems.add("chamber " + c.id() + " has no use");
        }
        for (Tunnel t : plan.tunnels()) {
            for (Pt p : CaveLayout.sample(t.points(), 3)) {
                long k = key((int) Math.round(p.x()), (int) Math.round(p.z()));
                if (!reach.contains(k)) problems.add("tunnel " + t.a() + "-" + t.b() + " breaks near " + Math.round(p.x()) + " " + Math.round(p.z()));
            }
        }
        for (Socket s : plan.sockets()) {
            int[] f = frontOf(s);
            if (!reach.contains(key(f[0], f[1]))) problems.add("socket " + s + " can't be reached");
            if (!reach.contains(key(s.x(), s.z()))) problems.add("socket " + s + " isn't on walkable ground");
            // The gate's footprint (two either side along its plane, one across) must be level, open and high.
            boolean alongX = s.facing() == 'N' || s.facing() == 'S';
            int level = floor[at(s.x(), s.z())];
            for (int a = -2; a <= 2; a++) {
                for (int b = -1; b <= 1; b++) {
                    int x = s.x() + (alongX ? a : b), z = s.z() + (alongX ? b : a);
                    if (!walkable(x, z) || floor[at(x, z)] != level || top[at(x, z)] < level + 8) problems.add("socket " + s + " has no room at " + x + " " + z);
                }
            }
        }
        // Columns the plan says people use: nothing walkable may be cut off from the start.
        int cut = 0;
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + depth; z++) if (walkable(x, z) && !reach.contains(key(x, z))) cut++;
        }
        if (cut > 0) problems.add(cut + " walkable columns are cut off from the start");
        return problems;
    }

    @Override
    public String toString() {
        return "CaveShape" + Arrays.asList(plan.chambers().size(), plan.tunnels().size());
    }
}
