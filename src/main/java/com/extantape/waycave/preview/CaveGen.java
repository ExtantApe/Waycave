package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Draws the preview cave from its own seed and a palette: one tall cavern, a winding connector with a hidden side
 * crevice, a small second chamber, and a gate. Shape, features and the material mix all come from the seed, so two
 * seeds give clearly different caves and the same seed always gives the same one.
 *
 * Floors are a height map (F, the top solid block) with a ceiling map (C, the top open block) over each column, plus
 * rock that bulges in above head height. Safety comes from the plan, not from luck: every route a player needs is
 * shaped into ramps of single steps, every drop of two or more gets a wall lip, water is one block deep, and nothing
 * walkable has less than six open blocks above it (nine in the caverns).
 */
public final class CaveGen {
    public static final int W = 176, H = 90, D = 124;
    static final int FB = 8;
    static final int HEAD = 6, CAVERN_HEAD = 9, GATE_HEAD = 14;

    final CavePlan plan;
    final Palette pal;
    final Random rng;
    final Noise n1, n2, n3, n4;
    final long seed;
    /** The seed the admin asked for. Gates are dealt from it on every try, so both ends of a gate always match. */
    final long asked;
    final int[][] floor = new int[W][D], ceil = new int[W][D];
    /** 0 rock, 1 cavern, 2 pad or path (shaped), 3 tunnel, 4 chamber two. */
    final byte[][] kind = new byte[W][D];
    final List<double[]> pathPts = new ArrayList<>();   // x, z, radius kept clear
    final int[] bandEdges;
    /** Scratch (concepts v3): the tended-garden floor, or null. */
    final Garden garden;

    double cx, cz, radiusBase, veinScale;
    int depthLine = -99, ribbonFrom = 999;
    double seamA = -999, seamB = -999;
    /** The crevice's mouth: walls round it stay unpocketed, so the rockfall meets plain rock. */
    int creviceX = -99, creviceZ = -99;
    double[] lobeA, lobeW, lobeR;
    double[][] domes; // x, z, height, sigma

    private CaveGen(long seed, long asked, Palette pal, int w, int h, int d) {
        this.seed = seed;
        this.asked = asked;
        this.pal = pal;
        this.plan = new CavePlan(w, h, d, seed, pal.id());
        rng = new Random(Noise.mix(seed));
        n1 = new Noise(seed); n2 = new Noise(seed * 31 + 7); n3 = new Noise(seed * 131 + 11); n4 = new Noise(seed * 977 + 3);
        garden = Garden.ON ? new Garden(this) : null;
        bandEdges = new int[64];
        double width = 0;
        for (int i = 0; i < bandEdges.length; i++) { width += (5 + rng.nextInt(9)) * pal.layerWidth(); bandEdges[i] = (int) Math.round(width); } // broad layers, calm at a distance
    }

    /** How many layouts one seed may try before giving up. Every shipped palette passes within a few. */
    static final int TRIES = 12;

    /**
     * The cave for a seed and a palette. The same seed and palette always give the same cave. Each layout is checked
     * with Checks.certify (gentle walk to every target, no drops, hazards or dark spots, visible walkway light); one
     * that fails is thrown away and the next layout for that seed is tried. If none passes, this throws, so a cave that
     * fails its checks is never handed out.
     *
     * The garden settings live in static fields, so generation holds one lock and puts them back afterwards; a palette
     * without a garden section leaves them as they are.
     */
    public static synchronized CavePlan generate(long seed, Palette pal) {
        boolean own = pal.garden() != null;
        if (own) { Garden.reset(); Garden.apply(pal.garden()); }
        try {
            java.util.List<String> last = java.util.List.of();
            for (int t = 0; t < TRIES; t++) {
                CaveGen g = new CaveGen(t == 0 ? seed : mix(seed, t), seed, pal, W, H, D);
                g.build();
                last = Checks.certify(g.plan);
                if (last.isEmpty()) {
                    g.plan.facts.put("layout try", String.valueOf(t + 1));
                    return g.plan;
                }
            }
            throw new IllegalStateException("no layout for seed " + seed + " with " + pal.id() + " passed its checks in " + TRIES
                + " tries; last problems: " + last.subList(0, Math.min(4, last.size())));
        } finally {
            if (own) Garden.reset();
        }
    }

    /** Checks a garden section without leaving its settings behind. */
    static synchronized void checkGarden(java.util.Map<String, Object> garden) {
        try { Garden.reset(); Garden.apply(garden); } finally { Garden.reset(); }
    }

    private static long mix(long seed, int t) {
        long z = seed + 0x9E3779B97F4A7C15L * t;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The cavern

    private void build() {
        cx = 58; cz = 64;
        radiusBase = 33 + rng.nextDouble() * 8;
        veinScale = 6 + rng.nextDouble() * 8;
        int lobes = 3 + rng.nextInt(4);
        lobeA = new double[lobes]; lobeW = new double[lobes]; lobeR = new double[lobes];
        for (int i = 0; i < lobes; i++) {
            double a;
            do a = rng.nextDouble() * Math.PI * 2 - Math.PI; while (Math.abs(a) < 0.8);
            lobeA[i] = a; lobeW[i] = 0.18 + rng.nextDouble() * 0.2; lobeR[i] = 5 + rng.nextDouble() * 7;
        }
        double ledgeAmp = 6 + rng.nextDouble() * 8;
        int step = 3 + rng.nextInt(3);
        // Base floor and a first ceiling, before routes are shaped.
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            double dn = norm(x, z);
            if (dn >= 1) continue;
            kind[x][z] = 1;
            double base = garden != null ? Garden.ground(this, x, z) : 2.5 + 2.5 * n1.fbm(x / 26.0, z / 26.0, 3);
            double wallness = clamp((dn - 0.5) / 0.4, 0, 1);
            double v = wallness * ledgeAmp * (0.55 + 0.45 * n2.fbm(x / 18.0, z / 18.0, 2));
            boolean ramp = n3.get(x / 14.0, z / 14.0) > 0.25;
            double t = ramp ? v : Math.floor(v / step) * step;
            floor[x][z] = FB + (int) Math.round(Math.max(0, base) + t);
        }
        double R = radiusBase;
        // Round 6: the same three anchors on every seed (spawn west, gate north, way on east), each turned a little.
        double ja = (rng.nextDouble() - 0.5) * 0.5, js = (rng.nextDouble() - 0.5) * 0.4;
        int[] spawn = {(int) Math.round(cx - 0.70 * R * Math.cos(js)), (int) Math.round(cz + 0.70 * R * Math.sin(js))};
        int[] gate = {(int) Math.round(cx + 0.66 * R * Math.sin(ja)), (int) Math.round(cz - 0.66 * R * Math.cos(ja))};
        int[] mouth = {(int) Math.round(cx + 0.78 * R), (int) cz};
        int[] way = {(int) cx + rng.nextInt(9) - 4, (int) Math.round(cz + 0.42 * R)};
        double poolAng = rng.nextDouble() * Math.PI * 0.8 + Math.PI * 0.1;
        int[] pool = {(int) Math.round(cx + Math.cos(poolAng) * 0.25 * R), (int) Math.round(way[1] + 4 + Math.sin(poolAng) * 0.15 * R)};
        pool[1] = Math.min(pool[1], (int) Math.round(cz + 0.6 * R));

        int fS = padHeight(spawn), fG = padHeight(new int[] {gate[0], gate[1] + 3}), fM = padHeight(mouth), fW = padHeight(way), fP = fW;
        shapePath(spawn, gate[0], gate[1] + 3, fS, fG);
        shapePath(spawn, way[0], way[1], fS, fW);
        shapePath(way, mouth[0], mouth[1], fW, fM);
        if (garden != null) {
            // Water sits in the lowest dip a path can reach from the junction, clear of the other destinations and of
            // the routes already laid, so its level plaza never cuts a step into one. Wide berth first, then a tighter one.
            int best = Integer.MAX_VALUE;
            for (double berth : new double[] {9.5, 7.5}) {
                for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
                    if (kind[x][z] == 0 || norm(x, z) > 0.62) continue;
                    double dw = Math.hypot(x - way[0], z - way[1]);
                    if (Math.hypot(x - spawn[0], z - spawn[1]) < 18 || Math.hypot(x - gate[0], z - gate[1] - 3) < 18 || Math.hypot(x - mouth[0], z - mouth[1]) < 15) continue;
                    if (!clearOfRoutes(x, z, berth)) continue;
                    int fp = padHeight(new int[] {x, z});
                    if (dw < 16 + 3 * Math.abs(fp - fW) || dw > 34) continue;
                    int score = floor[x][z] * 100 + (int) dw;
                    if (score < best) { best = score; pool[0] = x; pool[1] = z; }
                }
                if (best < Integer.MAX_VALUE) break;
            }
            fP = padHeight(pool);
            plan.facts.put("junction at", way[0] + "," + way[1]);
            plan.facts.put("pool at", pool[0] + "," + pool[1]);
            plan.facts.put("pool clear of routes", best < Integer.MAX_VALUE ? "yes" : "no");
        }
        if (Math.hypot(pool[0] - way[0], pool[1] - way[1]) > 15) shapePath(way, pool[0], pool[1], fW, fP);
        if (garden != null) {
            int[][] spots = {spawn, {gate[0], gate[1] + 3}, mouth, way, pool};
            int[] radii = {8, 8, 5, 5, 6};
            for (int i = 0; i < spots.length; i++) garden.accent(spots[i][0], spots[i][1], radii[i]);
        }
        // The passage's first stretch is a route too, out past the cavern's east wall at the mouth's height.
        int eastEdge = mouth[0];
        for (int x = mouth[0]; x < W; x++) for (int z = (int) cz - 3; z <= cz + 3; z++) if (kind[x][z] == 1) eastEdge = Math.max(eastEdge, x);
        shapePath(mouth, eastEdge + 3, (int) cz, fM, fM);
        pad(spawn[0], spawn[1], 8, fS);
        pad(gate[0], gate[1] + 3, 8, fG);
        pad(mouth[0], mouth[1], 5, fM);
        pad(way[0], way[1], 5, fW);
        pad(pool[0], pool[1], 6, fP);
        poolAt = pool.clone();
        if (!Boolean.getBoolean("nolookout")) lookout(new int[][] {spawn, {gate[0], gate[1] + 3}, way, pool}, new int[] {fS, fG, fW, fP}, R);

        // Landmark and domes: the landmark stands under the highest dome, clear of every route.
        double[] lm = null;
        double lmR = 4 + rng.nextDouble() * 2.5;
        for (int tries = 0; tries < 400 && lm == null; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, r = rng.nextDouble() * 0.35 * R;
            double x = cx + Math.cos(a) * r, z = cz + Math.sin(a) * r;
            if (clearOfRoutes(x, z, lmR + 5)) lm = new double[] {x, z};
        }
        if (lm == null) lm = new double[] {cx, cz - 0.15 * R};
        double peak = 46 + rng.nextDouble() * 14;
        int domeCount = 2 + rng.nextInt(3);
        domes = new double[domeCount + 1][];
        domes[0] = new double[] {lm[0], lm[1], peak - 10, R * 0.45};
        for (int i = 1; i <= domeCount; i++) {
            double a = rng.nextDouble() * Math.PI * 2, r = (0.3 + rng.nextDouble() * 0.4) * R;
            domes[i] = new double[] {cx + Math.cos(a) * r, cz + Math.sin(a) * r, 14 + rng.nextDouble() * 22, R * (0.18 + rng.nextDouble() * 0.12)};
        }
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            if (kind[x][z] == 0) continue;
            double dn = Math.min(1, norm(x, z));
            double dome = 10;
            for (double[] dm : domes) {
                double dd = Math.hypot(x - dm[0], z - dm[1]) / dm[3];
                dome = Math.max(dome, 10 + dm[2] * Math.exp(-dd * dd));
            }
            double taper = smooth(clamp((1 - dn) / 0.3, 0, 1));
            double c = FB + dome * (0.35 + 0.65 * taper) + 3 * n3.fbm(x / 9.0, z / 9.0, 2);
            ceil[x][z] = Math.min(H - 8, Math.max(floor[x][z] + CAVERN_HEAD, (int) Math.round(c)));
        }
        for (int x = gate[0] - 9; x <= gate[0] + 9; x++) for (int z = gate[1] - 8; z <= gate[1] + 12; z++)
            if (x >= 0 && z >= 0 && x < W && z < D && kind[x][z] != 0) ceil[x][z] = Math.max(ceil[x][z], floor[x][z] + GATE_HEAD);

        carveCavern();
        int lowest = Integer.MAX_VALUE, highest = 0;
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) if (kind[x][z] != 0) {
            lowest = Math.min(lowest, floor[x][z]); highest = Math.max(highest, ceil[x][z]);
        }
        plan.facts.put("radius", Math.round(R));
        plan.facts.put("peak above lowest floor", highest - lowest);
        plan.facts.put("lowest floor", lowest);
        depthLine = lowest + 3;
        ribbonFrom = lowest + 20;
        seamA = ribbonFrom + 20 + 9 + rng.nextInt(8);
        seamB = rng.nextBoolean() ? seamA + 9 + rng.nextInt(6) : -999;

        // Connector, crevice and the second chamber.
        int bx = passage(mouth, fM);
        landmark(lm, lmR);
        columns(lm, lmR);
        fillRock();
        lips();
        pool(pool, fP);
        placeGate(gate, fG);
        markers(spawn, fS, gate, fG, mouth, fM);
        if (garden != null) garden.pave();
        Features.grow(this);
        new CaveDress(this).run();
        gateApron();
        raiseLipsBesideSlabs();
        gateBackdrop();
        breathers();
        drawMap();
        lookoutLamps();
        pathLamps();
        ceilingWash();
        groundRules();
        trimFlareDrops();
        restampGate();
        Light.fill(plan, plan.targets.get("spawn"), this::lightSpot);
        plan.breathe.removeIf(b -> !plan.get(b[0], b[1], b[2]).equals(Blocks.AIR));
        plan.facts.put("passage bend x", bx);
    }

    double radiusAt(double ang) {
        double r = radiusBase * (1 + 0.16 * n1.get(Math.cos(ang) * 1.6 + 10, Math.sin(ang) * 1.6 + 10));
        for (int i = 0; i < lobeA.length; i++) {
            double da = Math.abs(Math.atan2(Math.sin(ang - lobeA[i]), Math.cos(ang - lobeA[i])));
            double t = Math.max(0, 1 - da / lobeW[i]);
            r += lobeR[i] * t * t;
        }
        return r;
    }

    double norm(double x, double z) { return Math.hypot(x - cx, z - cz) / radiusAt(Math.atan2(z - cz, x - cx)); }

    int padHeight(int[] p) { return clampI(kind[p[0]][p[1]] != 0 ? floor[p[0]][p[1]] : FB + 2, FB, FB + 3); }

    void pad(int px, int pz, int r, int f) {
        for (int x = px - r - 2; x <= px + r + 2; x++) for (int z = pz - r - 2; z <= pz + r + 2; z++) {
            if (x < 1 || z < 1 || x >= W - 1 || z >= D - 1) continue;
            double dist = Math.hypot(x - px, z - pz);
            if (dist <= r) {
                floor[x][z] = f; kind[x][z] = (byte) Math.max(kind[x][z], 2);
                // A garden pad is a small paved plaza at its middle, with lawn round it.
                if (garden != null && dist <= 3.2) { garden.paved[x][z] = true; garden.routeD[x][z] = Math.min(garden.routeD[x][z], dist); }
            }
            else if (dist <= r + 1.6 && kind[x][z] != 0) floor[x][z] = Math.max(floor[x][z], f - 1);
        }
        pathPts.add(new double[] {px, pz, r});
    }

    /**
     * A route of single steps three blocks wide from one pad to another: heights follow the ground but change by at most
     * one every three blocks, stay level for seven blocks at each end, and the shoulders beside it are raised to within one
     * step, so a lip, where one is needed, always stands outside the route.
     */
    void shapePath(int[] from, int tx, int tz, int hStart, int hEnd) {
        double len = Math.hypot(tx - from[0], tz - from[1]);
        int n = Math.max(2, (int) Math.ceil(len));
        double bend = (rng.nextDouble() - 0.5) * 0.3 * len, bend2 = 0;
        if (garden != null) {
            // A long S: one main bend and a smaller counter-bend, always the same way round for a given seed.
            bend = (rng.nextDouble() < 0.5 ? -1 : 1) * (0.6 + 0.4 * rng.nextDouble()) * Garden.WIND * len;
            bend2 = (rng.nextDouble() - 0.5) * 0.8 * Garden.WIND * len;
        }
        double[][] pts = new double[n + 1][2];
        int[] hs = new int[n + 1];
        double nx = -(tz - from[1]) / len, nz = (tx - from[0]) / len;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, s = Math.sin(Math.PI * t) * bend + Math.sin(2 * Math.PI * t) * bend2;
            pts[i][0] = from[0] + (tx - from[0]) * t + nx * s;
            pts[i][1] = from[1] + (tz - from[1]) * t + nz * s;
        }
        if (spurCheck) {
            // Round 8: the lookout's chord test ran on the straight line, but the spur is laid along its S-bend, and at seed
            // 20371995 the bend crossed the gate plaza six blocks above it, leaving a pit ringed with lips across the walk.
            // Test the bent line itself: clear of every pad but its own start, and clear of every other route.
            for (int i = 0; i <= n; i++) {
                double px = pts[i][0], pz = pts[i][1], fromStart = Math.hypot(px - from[0], pz - from[1]);
                if (px < 2 || pz < 2 || px >= W - 2 || pz >= D - 2 || norm(px, pz) > 0.95) throw new IllegalStateException("spur leaves the cavern");
                for (double[] q : pathPts) {
                    boolean own = Math.hypot(q[0] - from[0], q[1] - from[1]) < 1.5;
                    if (q[2] >= 3 && !own && Math.hypot(px - q[0], pz - q[1]) < q[2] + 3) throw new IllegalStateException("spur crosses a pad");
                    if (q[2] < 3 && fromStart > 7 && Math.hypot(q[0] - from[0], q[1] - from[1]) > 7 && Math.hypot(px - q[0], pz - q[1]) < 3.4)
                        throw new IllegalStateException("spur crosses a route");
                }
            }
        }
        int h = hStart, last = -99;
        for (int i = 0; i <= n; i++) {
            int left = n - i;
            if (i < 7 || left < 7) { hs[i] = i < 7 ? hStart : hEnd; if (left < 7 && h != hEnd) throw new IllegalStateException("path too short"); h = hs[i]; continue; }
            int x = (int) Math.round(pts[i][0]), z = (int) Math.round(pts[i][1]);
            int want = kind[x][z] != 0 ? clampI(floor[x][z], FB, FB + 10) : h;
            int next = h;
            if (i - last >= 3) {
                int towardWant = h + Integer.signum(want - h), towardEnd = h + Integer.signum(hEnd - h);
                if (Math.abs(towardWant - hEnd) * 3 <= left - 7 - 3) next = towardWant;
                else next = towardEnd;
            }
            if (next != h) last = i;
            h = next; hs[i] = h;
        }
        for (int i = 0; i <= n; i++) pathPts.add(new double[] {pts[i][0], pts[i][1], 1.6});
        if (garden != null) { int m = n / 2 + (bend2 > 0 ? -n / 6 : n / 6); garden.accent(pts[m][0], pts[m][1], 0); }
        // Path cells take the nearest sample's height; banks on both sides grade to within one step.
        double reachOut = Math.abs(bend) + Math.abs(bend2) * 1.2;
        int minX = (int) Math.floor(Math.min(from[0], tx) - reachOut - 5), maxX = (int) Math.ceil(Math.max(from[0], tx) + reachOut + 5);
        int minZ = (int) Math.floor(Math.min(from[1], tz) - reachOut - 5), maxZ = (int) Math.ceil(Math.max(from[1], tz) + reachOut + 5);
        for (int x = Math.max(1, minX); x <= Math.min(W - 2, maxX); x++) for (int z = Math.max(1, minZ); z <= Math.min(D - 2, maxZ); z++) {
            double best = 1e9; int bi = -1;
            for (int i = 0; i <= n; i++) { double dd = Math.hypot(x - pts[i][0], z - pts[i][1]); if (dd < best) { best = dd; bi = i; } }
            if (best <= 1.6) {
                floor[x][z] = hs[bi]; kind[x][z] = (byte) Math.max(kind[x][z], 2);
                if (garden != null && kind[x][z] != 0) { garden.paved[x][z] = true; garden.routeD[x][z] = Math.min(garden.routeD[x][z], best); }
            }
            else if (best <= 6.4 && kind[x][z] == 1) { // banks only: earlier paths and pads keep their own heights
                // Banks grade toward the path from both sides: one step at the edge, one more each ring out.
                // Measured against every path height within reach of this cell, so a bank on the inside of a climbing
                // bend sits within one step of the lowest path cell beside it as well as the nearest.
                int slack = 1 + (int) ((best - 1.6) / 1.6), lo = hs[bi], hi = hs[bi];
                for (int i = 0; i <= n; i++) if (Math.hypot(x - pts[i][0], z - pts[i][1]) <= best + 1.7) { lo = Math.min(lo, hs[i]); hi = Math.max(hi, hs[i]); }
                int min = hi - slack, max = lo + slack;
                floor[x][z] = min <= max ? clampI(floor[x][z], min, max) : (lo + hi) / 2;
            }
        }
    }

    boolean clearOfRoutes(double x, double z, double r) {
        for (double[] p : pathPts) if (Math.hypot(x - p[0], z - p[1]) < r + p[2]) return false;
        return true;
    }

    /** Opens the cavern: open from the floor up, with rock bulging in above head height. */
    void carveCavern() {
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            if (kind[x][z] == 0) continue;
            int f = floor[x][z], c = ceil[x][z];
            double ang = Math.atan2(z - cz, x - cx), dist = Math.hypot(x - cx, z - cz);
            double r = radiusAt(ang);
            // Rock bulges in only well above the highest floor nearby, so a bulge never makes a low shelf off a ledge.
            int near = f;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                if (x + dx >= 0 && z + dz >= 0 && x + dx < W && z + dz < D && kind[x + dx][z + dz] != 0) near = Math.max(near, floor[x + dx][z + dz]);
            for (int y = f + 1; y <= c; y++) {
                boolean open = y <= near + CAVERN_HEAD + 1 || kind[x][z] == 2;
                if (!open) {
                    double bulge = 0.88 + 0.12 * (0.5 + 0.5 * n2.get(Math.cos(ang) * 2.2, y / 8.0, Math.sin(ang) * 2.2));
                    open = dist < r * bulge;
                }
                if (open) plan.set(x, y, z, Blocks.AIR);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The passage

    /**
     * Segment A runs east from the mouth pad, bends north into segment B (out of sight of the cavern), and B ends in rock.
     * On B's east wall a crevice two blocks wide opens: two blocks of niche anyone may stand in, then two blocks that a
     * player without access is shown as fallen rock, then the hidden way on, which winds to the second chamber.
     */
    int passage(int[] mouth, int fM) {
        int maxX = 0;
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) if (kind[x][z] != 0) maxX = Math.max(maxX, x);
        int bx = Math.max(mouth[0] + 12, maxX + 7);
        int zA = mouth[1];
        creviceX = bx + 4; creviceZ = zA - 9;
        tube(new double[][] {{mouth[0], zA}, {bx, zA}}, 1.5, fM, fM);
        tube(new double[][] {{bx, zA}, {bx, zA - 12}}, 1.5, fM, fM);
        mapRoom(bx, zA, fM);
        int zc = zA - 9;
        for (int x = bx + 2; x <= bx + 9; x++) for (int z = zc; z <= zc + 1; z++) {
            kind[x][z] = 3; floor[x][z] = fM; ceil[x][z] = fM + HEAD;
            for (int y = fM + 1; y <= fM + HEAD; y++) plan.set(x, y, z, Blocks.AIR);
            if (z == zc + (x % 2 == 0 ? 0 : 1)) for (int y = fM + HEAD + 1; y <= fM + HEAD + 2 + (x % 3); y++) plan.set(x, y, z, Blocks.AIR);
            if (x <= bx + 3) plan.niche.add(new int[] {x, z});
            else if (x <= bx + 5) plan.rockfall.add(new int[] {x, z});
        }
        plan.protectedFromX = bx + 4;
        plan.rockfallTop = fM + HEAD;
        for (String r : pal.strata().subList(0, Math.min(3, pal.strata().size()))) plan.rockfallMix.add(mc(r));
        plan.rockfallMix.add(mc(pal.floor().keySet().iterator().next()));
        plan.rockfallCap = mc(pal.floor().keySet().iterator().next());
        // The palette's hanging growth reaches into the niche from its roof, so the dead end reads as old and natural.
        String roots = pal.hang().isEmpty() ? null : pal.hang().keySet().iterator().next();
        if (roots != null) for (int z = zc; z <= zc + 1; z++) plan.set(bx + 3, fM + HEAD, z, CaveDress.strandCell(roots, true, false));
        // The niche's sides bulge: one cell widens it on one side, full height, so it reads as a cleft and not a slot.
        int bx2 = bx + 2 + (hash(bx, fM, zc, 52) < 0.5 ? 0 : 1), side2 = hash(bx, fM, zc, 53) < 0.5 ? zc - 1 : zc + 2;
        for (int y = fM + 1; y <= fM + HEAD; y++) plan.set(bx2, y, side2, Blocks.AIR);
        kind[bx2][side2] = 3; floor[bx2][side2] = fM; ceil[bx2][side2] = fM + HEAD;
        plan.niche.add(new int[] {bx2, side2});
        // Beyond the rockfall the crevice wanders: it widens in places and its walls are pocketed, so it isn't a slot.
        for (int x = bx + 6; x <= bx + 9; x++) {
            int side = hash(x, fM, zc, 50) < 0.5 ? zc - 1 : zc + 2;
            if (hash(x, fM, zc, 51) < 0.6) for (int y = fM + 1; y <= fM + HEAD; y++) if (plan.isVoid(x, y, side) || isRock(x, y, side)) {
                plan.set(x, y, side, Blocks.AIR); kind[x][side] = 3; floor[x][side] = fM; ceil[x][side] = Math.max(ceil[x][side], fM + HEAD);
            }
        }
        int f2 = fM + rng.nextInt(5) - 1;
        double c2x = bx + 27, c2z = zc - 3 + rng.nextInt(5) - 2;
        double r2 = 9 + rng.nextDouble() * 3;
        int ex = (int) Math.round(c2x - r2 + 2);
        tube(new double[][] {{bx + 9, zc + 0.5}, {bx + 13, zc - 5}, {bx + 18, zc + 1}, {ex, c2z}}, 1.4, fM, f2);
        // Chamber two: a small dome with a gently rolling floor.
        for (int x = (int) (c2x - r2 - 2); x <= c2x + r2 + 2; x++) for (int z = (int) (c2z - r2 - 2); z <= c2z + r2 + 2; z++) {
            if (x < 1 || z < 1 || x >= W - 1 || z >= D - 1) continue;
            double ang = Math.atan2(z - c2z, x - c2x), rr = r2 * (1 + 0.15 * n4.get(Math.cos(ang) * 2 + 5, Math.sin(ang) * 2 + 5));
            double dd = Math.hypot(x - c2x, z - c2z);
            if (dd > rr) continue;
            int f = f2 + (int) Math.round(0.8 * n4.fbm(x / 9.0, z / 9.0, 2));
            double t = 1 - dd / rr;
            int c = f + HEAD + 2 + (int) Math.round((10 + rng.nextInt(1) + 6 * n3.get(x / 7.0, z / 7.0)) * Math.sqrt(t));
            kind[x][z] = 4; floor[x][z] = f; ceil[x][z] = c;
            for (int y = 0; y < H; y++) if (y > f && y <= c) plan.set(x, y, z, Blocks.AIR);
        }
        // Where the dome's rolling floor meets the tunnel, no step may be more than one: higher cells settle down.
        int settled = 0;
        for (boolean moved = true; moved; ) {
            moved = false;
            for (int x = bx; x < W - 1; x++) for (int z = 1; z < D - 1; z++) {
                if (kind[x][z] != 3 && kind[x][z] != 4) continue;
                int low = floor[x][z];
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int k = kind[x + d[0]][z + d[1]];
                    if (k == 3 || k == 4) low = Math.min(low, floor[x + d[0]][z + d[1]]);
                }
                if (floor[x][z] > low + 1) {
                    for (int y = low + 2; y <= floor[x][z]; y++) plan.set(x, y, z, Blocks.AIR);
                    floor[x][z] = low + 1; moved = true; settled++;
                }
            }
        }
        plan.facts.put("chamber cells settled", settled);
        // Cavern ground that ends two or more above the tunnel beside it would be a drop into the tunnel. Those cells
        // become rock to the ceiling, so the tunnel keeps a wall there.
        int walled = 0;
        for (int x = 1; x < W - 1; x++) for (int z = 1; z < D - 1; z++) {
            if (kind[x][z] != 1) continue;
            boolean high = false;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int k = kind[x + d[0]][z + d[1]];
                if ((k == 3 || k == 4) && floor[x][z] >= floor[x + d[0]][z + d[1]] + 2) high = true;
            }
            if (!high) continue;
            for (int y = floor[x][z] + 1; y < H; y++) {
                if (!plan.get(x, y, z).equals(Blocks.AIR)) break;
                plan.set(x, y, z, CavePlan.VOID);
            }
            kind[x][z] = 0; walled++;
        }
        plan.facts.put("tunnel edges walled", walled);
        // Wall pockets are cut four up from the tunnel floor beside them as it was then; where the floor later climbed,
        // or a neighbouring stretch sits higher, a pocket can end up in reach. Refill any below four up from the highest
        // tunnel floor beside it.
        int refilled = 0;
        for (int x = 1; x < W - 1; x++) for (int z = 1; z < D - 1; z++) {
            if (x < 1 || kind[x][z] != 0) continue;
            int hi = -1;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int k = kind[x + dx][z + dz];
                if (k == 3 || k == 4) hi = Math.max(hi, floor[x + dx][z + dz]);
            }
            if (hi < 0) continue;
            for (int y = 1; y <= hi + 3; y++) if (plan.get(x, y, z).equals(Blocks.AIR)) { plan.set(x, y, z, CavePlan.VOID); refilled++; }
            // Where the rock cell is open to the cavern above, a refill that stopped here would leave a ledge over the
            // tunnel. Keep filling until the open air ends.
            for (int y = hi + 4; y < H && plan.get(x, y, z).equals(Blocks.AIR); y++) { plan.set(x, y, z, CavePlan.VOID); refilled++; }
        }
        plan.facts.put("tunnel pockets refilled", refilled);
        plan.targets.put("chamber two", new int[] {(int) c2x, floor[(int) c2x][(int) c2z] + 1, (int) c2z});
        plan.facts.put("chamber two radius", Math.round(r2));
        return bx;
    }

    /** A tunnel along a polyline, half-width r, open six high, floors changing by one at most every three blocks. */
    void tube(double[][] line, double r, int hStart, int hEnd) {
        List<double[]> pts = new ArrayList<>();
        for (int s = 0; s + 1 < line.length; s++) {
            double len = Math.hypot(line[s + 1][0] - line[s][0], line[s + 1][1] - line[s][1]);
            int n = Math.max(1, (int) Math.ceil(len));
            for (int i = (s == 0 ? 0 : 1); i <= n; i++) {
                double t = i / (double) n;
                pts.add(new double[] {line[s][0] + (line[s + 1][0] - line[s][0]) * t, line[s][1] + (line[s + 1][1] - line[s][1]) * t});
            }
        }
        int n = pts.size() - 1;
        int[] hs = new int[n + 1];
        int h = hStart, last = -99;
        for (int i = 0; i <= n; i++) {
            int left = n - i;
            if (h != hEnd && i - last >= 3 && i >= 3) { h += Integer.signum(hEnd - h); last = i; }
            hs[i] = h;
            if (left == 0 && h != hEnd) throw new IllegalStateException("tunnel too short for its climb");
        }
        for (int i = 0; i <= n; i++) {
            double[] p = pts.get(i);
            // The width wanders: bays open on one side or the other, so the walls never run straight for long.
            double rr = r + 0.15 + 0.55 * Math.max(0, n4.get(p[0] / 4.0, p[1] / 4.0)) + 0.25 * n2.get(p[0] / 2.0, p[1] / 2.0);
            for (int x = (int) Math.floor(p[0] - rr - 1); x <= p[0] + rr + 1; x++) for (int z = (int) Math.floor(p[1] - rr - 1); z <= p[1] + rr + 1; z++) {
                if (x < 1 || z < 1 || x >= W - 1 || z >= D - 1 || Math.hypot(x - p[0], z - p[1]) > Math.max(1.1, rr)) continue;
                if (kind[x][z] == 1 || kind[x][z] == 2) continue; // the cavern side keeps its own floor
                if (kind[x][z] == 3 && floor[x][z] != hs[i]) continue;
                // Past the base width only where no other stretch of tunnel at another height is beside it.
                if (Math.hypot(x - p[0], z - p[1]) > r && !widenable(x, z, hs[i])) continue;
                // An arched roof: full width up to six over the floor, then narrowing to a ridge two to four higher.
                double dd = Math.hypot(x - p[0], z - p[1]) / Math.max(1.1, rr);
                int ridge = hs[i] + HEAD + 2 + (int) Math.round(1 + n3.get(x / 4.0, z / 4.0));
                int top = hs[i] + HEAD + (int) Math.floor((ridge - hs[i] - HEAD) * Math.sqrt(Math.max(0, 1 - dd * dd)));
                kind[x][z] = 3; floor[x][z] = hs[i]; ceil[x][z] = Math.max(ceil[x][z], top);
                for (int y = hs[i] + 1; y <= ceil[x][z]; y++) plan.set(x, y, z, Blocks.AIR);
                // Scallops and pockets in the walls from four blocks up, one or two deep, so the sides are worn and
                // uneven. Four up is out of reach even where the floor beside has climbed one; above head height they run freely.
                for (int y = hs[i] + 4; y <= ridge; y++) {
                    double v = n1.get(x / 3.0, y / 2.5, z / 3.0);
                    if (v < (y > hs[i] + HEAD ? 0.15 : 0.32)) continue;
                    for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        for (int depth = 1; depth <= (v > 0.5 ? 2 : 1); depth++) {
                            int ox = x + o[0] * depth, oz = z + o[1] * depth;
                            if (Math.abs(ox - creviceX) <= 3 && Math.abs(oz - creviceZ) <= 3) continue;
                            if (ox > 0 && oz > 0 && ox < W - 1 && oz < D - 1 && kind[ox][oz] == 0 && plan.isVoid(ox, y, oz)) plan.set(ox, y, oz, Blocks.AIR);
                        }
                    }
                }
            }
        }
    }

    boolean widenable(int x, int z, int h) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            int xx = x + dx, zz = z + dz;
            if (xx >= 0 && zz >= 0 && xx < W && zz < D && kind[xx][zz] != 0 && Math.abs(floor[xx][zz] - h) >= 1) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Rock, landmark, columns

    void landmark(double[] lm, double r) {
        int kindOf = rng.nextInt(3);
        String[] names = {"great column", "hanging spire", "leaning twins"};
        plan.facts.put("landmark", names[kindOf]);
        int lx = (int) Math.round(lm[0]), lz = (int) Math.round(lm[1]);
        int f = floor[lx][lz], c = ceil[lx][lz], top = highestFloorNear(lx, lz, r * 2.4);
        double lean = (rng.nextDouble() - 0.5) * 0.25;
        for (int y = f + 1; y <= c + 2; y++) {
            // Up to six blocks over the floor the sides stay vertical, so nothing can be climbed like stairs.
            double t = (Math.max(y, top + 7) - f) / (double) Math.max(1, c - f);
            int yy = Math.max(y, top + 7);
            for (int part = 0; part < (kindOf == 2 ? 2 : 1); part++) {
                double ox = lm[0], oz = lm[1], rr;
                // Shapes only widen upward above the vertical base, so no shelf ever forms that a ledge could lead onto.
                double flare = Math.pow(Math.max(0, (t - 0.55) / 0.45), 2);
                if (kindOf == 0) rr = r * (0.8 + 0.7 * flare);
                else if (kindOf == 1) {
                    double tip = Math.max(12 + (c - f - 12) * 0.25, top - f + 9);
                    rr = (y - f) < tip ? 0 : r * 1.3 * Math.pow((y - f - tip) / (c - f - tip), 0.7);
                } else {
                    double side = part == 0 ? -1 : 1;
                    ox = lm[0] + side * (r * 0.9) * (1 - t) + lean * (yy - f);
                    oz = lm[1] + side * lean * 8 * (1 - t);
                    rr = r * (0.6 + 0.4 * flare);
                }
                if (rr <= 0) continue;
                for (int x = (int) (ox - rr - 2); x <= ox + rr + 2; x++) for (int z = (int) (oz - rr - 2); z <= oz + rr + 2; z++) {
                    double wob = 1 + 0.15 * n1.get(x / 3.0, yy / 4.0, z / 3.0);
                    if (Math.hypot(x - ox, z - oz) <= rr * wob && plan.get(x, y, z).equals(Blocks.AIR) && !nearRoute(x, z, 1))
                        plan.set(x, y, z, mc(banded(pal.landmark(), x, y, z)));
                }
            }
        }
        plan.facts.put("landmark at", lx + "," + lz);
    }

    void columns(double[] lm, double lmR) {
        int count = 2 + rng.nextInt(5);
        int made = 0;
        for (int tries = 0; tries < 300 && made < count; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, rad = (0.25 + rng.nextDouble() * 0.6) * radiusBase;
            double x0 = cx + Math.cos(a) * rad, z0 = cz + Math.sin(a) * rad, r = 1.4 + rng.nextDouble() * 1.8;
            if (norm(x0, z0) > 0.85 || !clearOfRoutes(x0, z0, r + 3) || Math.hypot(x0 - lm[0], z0 - lm[1]) < lmR + r + 6) continue;
            int f = floor[(int) x0][(int) z0], c = ceil[(int) x0][(int) z0], top = highestFloorNear((int) x0, (int) z0, r * 2.6);
            for (int y = f + 1; y <= c + 1; y++) {
                // Round 7: t stops at 1. Where a floor nearby stands higher than this column's own ceiling allows,
                // t ran past 1 and the flare grew to twelve blocks, burying a raised Lookout under rock.
                double t = Math.min(1, (Math.max(y, top + 7) - f) / (double) Math.max(1, c - f));
                double rr = r * (0.85 + 0.7 * Math.pow(Math.max(0, (t - 0.6) / 0.4), 2));
                for (int x = (int) (x0 - rr - 1); x <= x0 + rr + 1; x++) for (int z = (int) (z0 - rr - 1); z <= z0 + rr + 1; z++)
                    if (Math.hypot(x - x0, z - z0) <= rr && plan.get(x, y, z).equals(Blocks.AIR)) plan.set(x, y, z, mc(banded(pal.column(), x, y, z)));
            }
            made++;
        }
        plan.facts.put("columns", made);
    }

    /** The highest floor within a radius: shapes stay straight-sided up to seven above it, so nothing overhangs a ledge low. */
    int highestFloorNear(int cx0, int cz0, double r) {
        int top = 0;
        for (int x = (int) (cx0 - r - 1); x <= cx0 + r + 1; x++) for (int z = (int) (cz0 - r - 1); z <= cz0 + r + 1; z++)
            if (x >= 0 && z >= 0 && x < W && z < D && kind[x][z] != 0 && Math.hypot(x - cx0, z - cz0) <= r + 1) top = Math.max(top, floor[x][z]);
        return top;
    }

    boolean nearRoute(int x, int z, double margin) {
        for (double[] p : pathPts) if (Math.hypot(x - p[0], z - p[1]) < p[2] + margin) return true;
        return false;
    }

    /** Rock within four blocks of any open space; the rest stays void. Bands follow the palette's strata. */
    void fillRock() {
        int w = plan.w, h = plan.h, d = plan.d;
        byte[] dist = new byte[w * h * d];
        java.util.Arrays.fill(dist, (byte) 127);
        int[] queue = new int[w * h * d];
        int qh = 0, qt = 0;
        for (int y = 0; y < h; y++) for (int z = 0; z < d; z++) for (int x = 0; x < w; x++)
            if (!plan.isVoid(x, y, z)) { int i = (y * d + z) * w + x; dist[i] = 0; queue[qt++] = i; }
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (qh < qt) {
            int i = queue[qh++], x = i % w, z = (i / w) % d, y = i / (w * d);
            if (dist[i] >= 4) continue;
            for (int[] dd : dirs) {
                int nx = x + dd[0], ny = y + dd[1], nz = z + dd[2];
                if (nx < 0 || ny < 0 || nz < 0 || nx >= w || ny >= h || nz >= d) continue;
                int j = (ny * d + nz) * w + nx;
                if (dist[j] != 127) continue;
                dist[j] = (byte) (dist[i] + 1);
                queue[qt++] = j;
                plan.set(nx, ny, nz, mc(rockAt(nx, ny, nz)));
            }
        }
        // Floors: the top block under every open column takes the palette's floor.
        for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) for (int y = 1; y < h; y++)
            if (plan.get(x, y, z).equals(Blocks.AIR) && isRock(x, y - 1, z)) {
                double t = 0.5 + 0.5 * n2.get(x / 9.0, y / 6.0, z / 9.0);
                plan.set(x, y - 1, z, mc(Palette.pick(pal.floor(), clamp(t + 0.06 * (hash(x, y, z, 1) - 0.5), 0, 0.999))));
            }
    }

    boolean isRock(int x, int y, int z) {
        String s = plan.get(x, y, z);
        return !s.equals(CavePlan.VOID) && !Blocks.passable(s) && !s.contains("_wall");
    }

    /**
     * Rock in broad flowing layers: each band bends with the walls and swells and thins, so from across the cavern the
     * strata read as a few coherent sweeps. Variety comes in large patches and small seams, with calm rock between.
     */
    String rockAt(int x, int y, int z) {
        double warp = 7 * n3.fbm(x / 36.0, z / 36.0, 2) + 2.2 * n1.get(x / 14.0, y / 10.0, z / 14.0);
        double yy = y + warp + 20;
        if (!pal.depths().isEmpty() && y + 2.5 * n2.get(x / 9.0, z / 9.0) < depthLine && norm(x, z) < 1.05)
            return pal.depths().get(n4.get(x / 6.0, y / 4.0, z / 6.0) > 0.1 && pal.depths().size() > 1 ? 1 : 0);
        // Round 6: one or two seams of the ribbon stone, set by the seed, instead of a stripe every thirteen blocks.
        if (pal.ribbon() != null && y > ribbonFrom && (Math.abs(yy - seamA) < 0.6 || Math.abs(yy - seamB) < 0.45)) return pal.ribbon();
        int band = 0;
        while (band < bandEdges.length - 1 && bandEdges[band] < yy) band++;
        String s = pal.strata().get(band % pal.strata().size());
        int k = 0;
        for (var e : pal.patches().entrySet()) {
            double ps = pal.patchSize();
            double v = n4.fbm(x / (20.0 * ps) + k * 101, y / (12.0 * ps), z / (20.0 * ps) + k * 57, 2);
            if (v > 0.42 - e.getValue() * 1.6) return e.getKey();
            k++;
        }
        if (Math.abs(n4.get(x / 6.0, y / 2.5, z / 6.0)) < 0.025 && n2.get(x / 30.0, y / 20.0, z / 30.0) > 0.35) { // rare stones gather in a few places
            double hr = hash(x, y, z, 3), acc = 0;
            for (var e : pal.rare().entrySet()) { acc += e.getValue() * 25; if (hr < acc) return e.getKey(); }
        }
        return s;
    }

    boolean paletteRockOrFloor(String data) {
        if (paletteRock(data)) return true;
        for (String f : pal.floor().keySet()) if (data.equals(mc(f))) return true;
        return false;
    }

    /** True for rock the palette made (layers, patches, columns), which growth may cover. Never gate or feature blocks. */
    boolean paletteRock(String data) {
        String n = Blocks.name(data);
        return !data.contains("[") && (pal.strata().contains(n) || pal.depths().contains(n) || pal.patches().containsKey(n)
            || n.equals(pal.ribbon()) || pal.column().contains(n) || pal.landmark().contains(n));
    }

    String banded(List<String> blocks, int x, int y, int z) {
        int i = (int) Math.floor((y + 2 * n1.get(x / 5.0, z / 5.0)) / 4.0);
        return blocks.get(Math.floorMod(i, blocks.size()));
    }

    /**
     * A wall lip on every floor block next to a drop of two or more. Where a neighbour stands a step higher, the lip is
     * two high, so it can't be stepped onto from there either.
     */
    void lips() {
        boolean[][] lip = new boolean[W][D];
        for (int x = 1; x < W - 1; x++) for (int z = 1; z < D - 1; z++) {
            if (kind[x][z] != 1 && kind[x][z] != 2) continue;
            int f = floor[x][z];
            if (!plan.get(x, f + 1, z).equals(Blocks.AIR)) continue;
            for (int dx = -1; dx <= 1 && !lip[x][z]; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int nx = x + dx, nz = z + dz;
                if (kind[nx][nz] == 0) continue;
                if (floor[nx][nz] <= f - 2 && Blocks.passable(plan.get(nx, f + 1, nz))) { lip[x][z] = true; break; }
            }
        }
        int count = 0;
        for (int x = 1; x < W - 1; x++) for (int z = 1; z < D - 1; z++) {
            if (!lip[x][z]) continue;
            int f = floor[x][z];
            boolean tall = false;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                if ((dx != 0 || dz != 0) && kind[x + dx][z + dz] != 0 && floor[x + dx][z + dz] >= f + 1) tall = true;
            plan.set(x, f + 1, z, wall(lip, x, z, true));
            if (tall && plan.get(x, f + 2, z).equals(Blocks.AIR)) plan.set(x, f + 2, z, wall(lip, x, z, false));
            count++;
        }
        plan.facts.put("lip blocks", count);
    }

    /**
     * Path slabs go down after the lips, and a slab lifts its walker half a block, enough to hop onto a one-high lip.
     * Any lip with a slab or higher floor beside it is raised to two high.
     */
    void raiseLipsBesideSlabs() {
        int raised = 0;
        for (int x = 1; x < W - 1; x++) for (int z = 1; z < D - 1; z++) {
            if (kind[x][z] != 1 && kind[x][z] != 2) continue;
            int f = floor[x][z];
            String low = plan.get(x, f + 1, z);
            if (!low.contains("_wall") || !plan.get(x, f + 2, z).equals(Blocks.AIR)) continue;
            boolean step = false;
            for (int dx = -1; dx <= 1 && !step; dx++) for (int dz = -1; dz <= 1 && !step; dz++) {
                if ((dx == 0 && dz == 0) || kind[x + dx][z + dz] == 0) continue;
                int nf = floor[x + dx][z + dz];
                if (nf >= f + 1 || (nf == f && plan.get(x + dx, f + 1, z + dz).contains("_slab"))) step = true;
            }
            if (step) { plan.set(x, f + 2, z, low); raised++; }
        }
        plan.facts.put("lips raised beside slabs", raised);
    }

    String wall(boolean[][] lip, int x, int z, boolean low) {
        String n = side(lip, x, z - 1), s = side(lip, x, z + 1), e = side(lip, x + 1, z), w = side(lip, x - 1, z);
        boolean straight = (n.equals("low") && s.equals("low") && e.equals("none") && w.equals("none"))
            || (e.equals("low") && w.equals("low") && n.equals("none") && s.equals("none"));
        return mc(pal.lip()) + "[east=" + e + ",north=" + n + ",south=" + s + ",up=" + (!straight) + ",waterlogged=false,west=" + w + "]";
    }

    private String side(boolean[][] lip, int x, int z) { return x >= 0 && z >= 0 && x < W && z < D && lip[x][z] ? "low" : "none"; }

    int[] poolZone;

    /**
     * Water one block deep, set into a level plaza so it can't run anywhere: a rounded pool or a thin winding stream,
     * as the palette says, with glints in its bed and the palette's glow in the water.
     */
    void pool(int[] p, int f) {
        boolean stream = pal.water().equals("stream");
        double r = 2.6 + rng.nextDouble() * 1.2, ang = rng.nextDouble() * Math.PI, phase = rng.nextDouble() * 6;
        java.util.Set<Long> in = new java.util.HashSet<>();
        for (int x = p[0] - 5; x <= p[0] + 5; x++) for (int z = p[1] - 5; z <= p[1] + 5; z++) {
            boolean wet;
            if (stream) {
                double u = (x - p[0]) * Math.cos(ang) + (z - p[1]) * Math.sin(ang), v = -(x - p[0]) * Math.sin(ang) + (z - p[1]) * Math.cos(ang);
                double w = 0.75 + 0.45 * (0.5 + 0.5 * Math.sin(u * 1.3 + phase));
                wet = Math.abs(u) <= 5 && Math.abs(v - 1.6 * Math.sin(u * 0.75 + phase)) <= w;
            } else wet = Math.hypot(x - p[0], z - p[1]) <= r * (1 + 0.2 * n4.get(x / 2.0, z / 2.0));
            if (wet && floor[x][z] == f && plan.get(x, f + 1, z).equals(Blocks.AIR)) in.add(key(x, z));
        }
        // Every wet cell's dry neighbours must be level floor, so water never runs.
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Long k : new java.util.ArrayList<>(in)) {
                int x = (int) (k >> 16), z = (int) (k & 0xFFFF);
                for (int[] dd : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = x + dd[0], nz = z + dd[1];
                    if (!in.contains(key(nx, nz)) && (floor[nx][nz] < f || Blocks.passable(plan.get(nx, f, nz)))) { in.remove(k); changed = true; break; }
                }
            }
        }
        int cells = 0;
        for (Long k : in) {
            int x = (int) (k >> 16), z = (int) (k & 0xFFFF);
            String bed = pal.poolBed();
            double h = hash(x, f, z, 9), acc = 0;
            for (var e : pal.poolGlints().entrySet()) { acc += e.getValue(); if (h < acc) { bed = e.getKey(); break; } }
            plan.set(x, f - 1, z, mc(bed));
            boolean glow = pal.poolGlow() != null && hash(x, f, z, 19) < 0.14;
            plan.set(x, f, z, glow ? "minecraft:" + pal.poolGlow() + "[pickles=" + (1 + (int) (hash(x, f, z, 29) * 4)) + ",waterlogged=true]" : Blocks.WATER);
            cells++;
        }
        plan.facts.put("water cells", cells);
        poolZone = new int[] {p[0] - 5, f + 1, p[1] - 5, p[0] + 5, f + 3, p[1] + 5};
        plan.clearZones.add(poolZone);
    }

    static long key(int x, int z) { return ((long) x << 16) | z; }

    void placeGate(int[] gate, int f) {
        // Every world's gate gets its signature from the seed asked for on every try; the preview's made-up world is called meadow.
        GateDesign.Signature sig = GateDesign.OVERRIDE != null ? GateDesign.OVERRIDE : GateDesign.deal(asked, List.of("meadow")).get("meadow");
        GateDesign.Blueprint bp = GateDesign.build(sig);
        int gx = gate[0], gy = f + 1, gz = gate[1];
        for (int a = GateDesign.A0; a <= GateDesign.A1; a++) for (int v = GateDesign.V0; v <= GateDesign.V1; v++)
            for (int dd = GateDesign.D0; dd <= GateDesign.D1; dd++) plan.set(gx + a, gy + v, gz + dd, Blocks.AIR);
        for (GateDesign.Part p : bp.parts()) plan.set(gx + p.a(), gy + p.v(), gz + p.d(), p.data());
        plan.gate = new int[] {gx, gy, gz};
        String w = sig.world().toLowerCase();
        gateWorld = w.endsWith("three") ? 3 : w.endsWith("two") ? 2 : w.endsWith("one") ? 1 : 0;
        gateGlass = sig.glass();
        plan.facts.put("gate signature", bp.signature().describe());
        plan.labels.add(new CavePlan.Label(gx + 0.5, gy + GateDesign.LABEL_V, gz + 0.5, "<green>" + Character.toUpperCase(sig.world().charAt(0)) + sig.world().substring(1)));
        // Clear in front (six), at the sides (three) and behind (six, so nothing hangs in view through the opening).
        plan.clearZones.add(new int[] {gx - 6, gy, gz - 7, gx + 6, gy + 12, gz + 7});
        plan.targets.put("gate", new int[] {gx, gy, gz + 3});
    }

    /**
     * The gate is laid again, block for block, once the dressing is done, so the cave's end always matches the meadow's.
     * Later steps (rock filling in round cracks, glow tidying) had changed a few of its blocks in the round 8 looks.
     */
    void restampGate() {
        if (plan.gate == null) return;
        GateDesign.Signature sig = GateDesign.OVERRIDE != null ? GateDesign.OVERRIDE : GateDesign.deal(asked, List.of("meadow")).get("meadow");
        int gx = plan.gate[0], gy = plan.gate[1], gz = plan.gate[2];
        for (int a = GateDesign.A0; a <= GateDesign.A1; a++) for (int v = GateDesign.V0; v <= GateDesign.V1; v++)
            for (int dd = GateDesign.D0; dd <= GateDesign.D1; dd++) plan.set(gx + a, gy + v, gz + dd, Blocks.AIR);
        for (GateDesign.Part p : GateDesign.build(sig).parts()) plan.set(gx + p.a(), gy + p.v(), gz + p.d(), p.data());
    }

    int gateWorld;
    String gateGlass;

    /**
     * Round 8: a paved apron in front of the gate, in the gate's own stone, with the world's number laid into it as bars
     * of concrete in the gate's glass color: one bar for world one, two for world two, three for world three. A player
     * who can't tell the glass colors apart still reads the number underfoot and in the gate's outline.
     */
    void gateApron() {
        if (garden == null || Garden.GATE_APRON == null || plan.gate == null) return;
        int gx = plan.gate[0], gy = plan.gate[1], gz = plan.gate[2], f = gy - 1, n = 0;
        String ap = mc(Garden.GATE_APRON);
        for (int a = -3; a <= 3; a++) for (int d = 1; d <= 5; d++) {
            int x = gx + a, z = gz + d;
            if (kind[x][z] == 0 || floor[x][z] != f || !isRock(x, f, z) || Blocks.water(plan.get(x, f, z))) continue;
            String at = plan.get(x, f + 1, z);
            if (!at.equals(Blocks.AIR) && !Blocks.PLANTS.contains(Blocks.name(at))) continue;
            if (!at.equals(Blocks.AIR)) {
                plan.set(x, f + 1, z, Blocks.AIR);
                if (at.contains("half=lower")) plan.set(x, f + 2, z, Blocks.AIR);
            }
            plan.set(x, f, z, ap);
            n++;
        }
        int[] bars = gateWorld == 3 ? new int[] {-2, 0, 2} : gateWorld == 2 ? new int[] {-1, 1} : gateWorld == 1 ? new int[] {0} : new int[0];
        if (gateGlass != null) for (int a : bars) for (int d = 2; d <= 4; d++)
            if (plan.get(gx + a, f, gz + d).equals(ap)) plan.set(gx + a, f, gz + d, mc(gateGlass + "_concrete"));
        plan.facts.put("gate apron cells", n);
        plan.facts.put("gate world", gateWorld);
    }

    /**
     * Round 8: behind the gate, a quiet wall. Rock faces seen through the opening turn to one plain block, and glowing
     * blocks, lanterns, strands, sprites and breathing spots there go, so the gate's outline and glass read against an
     * even ground instead of a busy one.
     */
    void gateBackdrop() {
        if (garden == null || Garden.GATE_BACKDROP == null || plan.gate == null) return;
        int gx = plan.gate[0], gy = plan.gate[1], gz = plan.gate[2], n = 0;
        String bd = mc(Garden.GATE_BACKDROP);
        int x0 = gx - 4, x1 = gx + 4, z0 = gz - 13, z1 = gz - 2, y0 = gy, y1 = gy + 10;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) {
            if (x < 1 || z < 1 || x >= W - 1 || z >= D - 1) continue;
            String b = plan.get(x, y, z), nm = Blocks.name(b);
            if (nm.equals("light")) continue;
            if (nm.endsWith("lantern") || Blocks.hanging(b) || nm.equals("iron_chain") || nm.equals("chain")) { plan.set(x, y, z, Blocks.AIR); continue; }
            if (Blocks.glow(b) > 0 && !Blocks.passable(b)) { plan.set(x, y, z, bd); n++; continue; }
            if (b.equals(Blocks.AIR) || Blocks.passable(b) || !isRock(x, y, z)) continue;
            boolean face = false;
            for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}})
                if (Blocks.seeThrough(plan.get(x + d[0], y + d[1], z + d[2]))) { face = true; break; }
            if (face) { plan.set(x, y, z, bd); n++; }
        }
        plan.sprites.removeIf(s -> s[0] >= x0 && s[0] < x1 + 1 && s[2] >= z0 && s[2] < z1 + 1 && s[1] >= y0 && s[1] < y1 + 1);
        plan.breathe.removeIf(b -> b[0] >= x0 && b[0] <= x1 && b[2] >= z0 && b[2] <= z1 && b[1] >= y0 && b[1] <= y1);
        plan.facts.put("gate backdrop blocks", n);
    }

    /** Ground a flower, grass or fern needs: the dirt family, as in game. Nylium is not in it. */
    static final java.util.Set<String> DIRT = java.util.Set.of("grass_block", "dirt", "coarse_dirt", "podzol", "rooted_dirt",
        "moss_block", "pale_moss_block", "mud", "muddy_mangrove_roots", "mycelium");
    /** Nether roots, sprouts and fungi also take nylium and soul soil. */
    static final java.util.Set<String> NETHER_PLANTS = java.util.Set.of("warped_roots", "crimson_roots", "nether_sprouts", "warped_fungus", "crimson_fungus");
    /** Dry grass and dead bushes also take sand and terracotta. */
    static final java.util.Set<String> DRY_PLANTS = java.util.Set.of("short_dry_grass", "tall_dry_grass", "dead_bush");
    /** Plants that only need a solid block under them. */
    static final java.util.Set<String> ANY_GROUND = java.util.Set.of("moss_carpet", "pale_moss_carpet", "leaf_litter");

    /**
     * Round 8: ground the way the game keeps it. Nylium with a block on it or a side open to the air turns to the
     * riser block (in game the side shows netherrack and a covered top turns to netherrack); grass, mycelium and podzol
     * under a solid block turn to dirt. Then every plant is checked against what it stands on, and one that the game
     * would pop off goes. Mushrooms go unless on mycelium, podzol or nylium, where bright light can't break them.
     */
    /**
     * Round 8: the last word on root flares. A one-high flare of wood, hyphae or stem standing on ground, with open air
     * above it, is cut back wherever a side has nothing within one block below its top, so stepping off a flare is never
     * a drop of two. Flares sit on terrain the generator lays first, and a floor step under one can turn a one-block flare
     * into a two-block ledge after flareOk has passed it (seeds 20316562 and 20324481). Runs until nothing changes.
     */
    void trimFlareDrops() {
        int cut = 0;
        for (boolean again = true; again; ) {
            again = false;
            for (int x = 1; x < W - 1; x++) for (int z = 1; z < D - 1; z++) for (int y = Math.max(2, floor[x][z] + 1); y <= Math.min(H - 3, floor[x][z] + 2); y++) {
                String b = plan.get(x, y, z);
                if (!woody(b) || !Blocks.passable(plan.get(x, y + 1, z)) || !plan.get(x, y + 2, z).equals(Blocks.AIR)) continue;
                if (inGate(x, y, z)) continue; // gate frames use wood accents and keep their shape
                if (Blocks.passable(plan.get(x, y - 1, z)) || Blocks.passable(plan.get(x, y - 2, z))) continue;
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = x + d[0], nz = z + d[1];
                    if (Blocks.passable(plan.get(nx, y, nz)) && Blocks.passable(plan.get(nx, y - 1, nz)) && plan.get(nx, y + 1, nz).equals(Blocks.AIR)) {
                        plan.set(x, y, z, Blocks.AIR); plan.set(x, y + 1, z, Blocks.AIR); cut++; again = true; break;
                    }
                }
            }
        }
        plan.facts.put("flare blocks cut for drops", cut);
    }

    boolean inGate(int x, int y, int z) {
        int[] g = plan.gate;
        return g != null && x >= g[0] + GateDesign.A0 - 1 && x <= g[0] + GateDesign.A1 + 1 && z >= g[2] + GateDesign.D0 - 1 && z <= g[2] + GateDesign.D1 + 1
            && y >= g[1] + GateDesign.V0 - 1 && y <= g[1] + GateDesign.V1;
    }

    public static boolean woody(String b) {
        return b.contains("_log") || b.contains("_wood") || b.contains("hyphae") || b.contains("mushroom_stem") || b.contains("_stem");
    }

    void groundRules() {
        String riser = mc(Garden.NYLIUM_RISER == null ? "warped_wart_block" : Garden.NYLIUM_RISER);
        int risen = 0, dirted = 0, popped = 0;
        for (int x = 1; x < W - 1; x++) for (int z = 1; z < D - 1; z++) for (int y = 1; y < plan.h - 1; y++) {
            String b = plan.get(x, y, z), n = Blocks.name(b);
            boolean nyl = n.endsWith("_nylium"), soil = n.equals("grass_block") || n.equals("mycelium") || n.equals("podzol");
            if (!nyl && !soil) continue;
            String up = plan.get(x, y + 1, z);
            // As in game: a block whose underside is a full face (a slab or stairs too) covers it; walls, fences and lanterns don't.
            String un = Blocks.name(up);
            boolean covered = !Blocks.seeThrough(up) && !un.endsWith("_wall") && !un.endsWith("_fence");
            if (soil) { if (covered) { plan.set(x, y, z, mc("dirt")); dirted++; } continue; }
            boolean side = false;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (Blocks.seeThrough(plan.get(x + d[0], y, z + d[1]))) side = true;
            if (covered || side) { plan.set(x, y, z, riser); risen++; }
        }
        for (int x = 1; x < W - 1; x++) for (int z = 1; z < D - 1; z++) for (int y = 1; y < plan.h - 1; y++) {
            String b = plan.get(x, y, z), n = Blocks.name(b);
            if (!Blocks.PLANTS.contains(n) || Blocks.hanging(b) || b.contains("half=upper")) continue;
            String under = Blocks.name(plan.get(x, y - 1, z));
            boolean ok;
            if (ANY_GROUND.contains(n)) ok = !Blocks.seeThrough(plan.get(x, y - 1, z)) && !under.endsWith("_slab") && !under.endsWith("_wall");
            else if (NETHER_PLANTS.contains(n)) ok = DIRT.contains(under) || under.endsWith("_nylium") || under.equals("soul_soil");
            else if (DRY_PLANTS.contains(n)) ok = DIRT.contains(under) || under.endsWith("sand") || under.endsWith("terracotta");
            else if (n.equals("brown_mushroom") || n.equals("red_mushroom")) ok = under.equals("mycelium") || under.equals("podzol") || under.endsWith("_nylium");
            else if (n.equals("small_dripleaf")) ok = DIRT.contains(under) || under.equals("clay");
            else ok = DIRT.contains(under);
            if (ok) continue;
            plan.set(x, y, z, Blocks.AIR);
            if (b.contains("half=lower")) plan.set(x, y + 1, z, Blocks.AIR);
            popped++;
        }
        // Round 8: a hanging plant whose support was cleared by a later pass would break as soon as the chunk updates.
        // Top down, so a strand below a removed one goes too.
        int unhung = 0;
        for (int x = 1; x < W - 1; x++) for (int z = 1; z < D - 1; z++) for (int y = plan.h - 2; y >= 1; y--) {
            String b = plan.get(x, y, z), n = Blocks.name(b);
            if (!Blocks.hanging(b) || n.equals("glow_lichen") || n.equals("amethyst_cluster") || n.equals("end_rod")) continue;
            if (n.equals("pointed_dripstone") && b.contains("vertical_direction=up")) continue;
            String up = plan.get(x, y + 1, z);
            // Leaves hold vines, roots and moss in game (their underside is a full face) even though light passes them.
            boolean held = (!Blocks.seeThrough(up) && !Blocks.passable(up)) || Blocks.name(up).endsWith("_leaves")
                || Blocks.name(up).startsWith(n.replace("_plant", ""));
            if (!held) { plan.set(x, y, z, Blocks.AIR); unhung++; }
        }
        plan.facts.put("hanging plants with nothing above removed", unhung);
        plan.facts.put("nylium turned to riser", risen);
        plan.facts.put("covered soil turned to dirt", dirted);
        plan.facts.put("plants removed (no root)", popped);
    }

    void markers(int[] spawn, int fS, int[] gate, int fG, int[] mouth, int fM) {
        plan.spawn = new int[] {spawn[0], fS + 1, spawn[1]};
        plan.spawnYaw = -90; // facing east, into the cavern
        plan.targets.put("spawn", plan.spawn);
        plan.targets.put("passage mouth", new int[] {mouth[0], fM + 1, mouth[1]});
        // The welcome sign: four blocks in front of the spawn, its middle two blocks over the floor, easy to read.
        double lx = spawn[0] + 4.5, ly = fS + 1 + 2.0, lz = spawn[1] + 0.5;
        plan.labels.add(new CavePlan.Label(lx, ly, lz, "<white>Welcome to Waycave, traveler!"));
        plan.clearZones.add(new int[] {spawn[0] + 1, fS + 1, spawn[1] - 3, spawn[0] + 7, fS + 5, spawn[1] + 3});
        plan.targets.put("welcome sign", new int[] {spawn[0] + 2, fS + 1, spawn[1]});
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Decoration

    /**
     * Spots for glows that swell and fade slowly, beside the glowing features. The plan leaves them as plain air: the
     * server breathes a light block there, over and above the hidden light that already keeps everything at 9.
     */
    void breathers() {
        int want = 10 + rng.nextInt(10);
        for (int tries = 0; tries < 6000 && plan.breathe.size() < want; tries++) {
            int x = 2 + rng.nextInt(W - 4), z = 2 + rng.nextInt(D - 4);
            if (kind[x][z] == 0) continue;
            int y = floor[x][z] + 3 + rng.nextInt(Math.max(1, ceil[x][z] - floor[x][z] - 3));
            if (!plan.get(x, y, z).equals(Blocks.AIR) || inZone(x, y, z)) continue;
            boolean nearGlow = false;
            for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++)
                if (Blocks.glow(plan.get(x + dx, y + dy, z + dz)) > 0 && !plan.get(x + dx, y + dy, z + dz).contains("light[")) nearGlow = true;
            if (nearGlow) plan.breathe.add(new int[] {x, y, z});
        }
    }

    /** In a clear zone other than the pool's (the pool's only keeps hanging things away; plants may grow at its edge). */
    boolean inZoneButPool(int x, int y, int z) {
        for (int[] b : plan.clearZones) if (b != poolZone && x >= b[0] && x <= b[3] && z >= b[2] && z <= b[5] && y >= b[1] - 1) return true;
        return false;
    }

    boolean inZone(int x, int y, int z) {
        for (int[] b : plan.clearZones) if (x >= b[0] && x <= b[3] && z >= b[2] && z <= b[5] && y >= b[1] - 1) return true;
        return false;
    }

    String faces(int x, int y, int z) {
        StringBuilder sb = new StringBuilder();
        if (isRock(x, y, z - 1)) sb.append("north=true,");
        if (isRock(x, y, z + 1)) sb.append("south=true,");
        if (isRock(x + 1, y, z)) sb.append("east=true,");
        if (isRock(x - 1, y, z)) sb.append("west=true,");
        return sb.toString();
    }

    static String opposite(String f) {
        return switch (f) { case "north" -> "south"; case "south" -> "north"; case "east" -> "west"; default -> "east"; };
    }

    static int[] offset(String f) {
        return switch (f) { case "north" -> new int[] {0, 0, -1}; case "south" -> new int[] {0, 0, 1}; case "east" -> new int[] {1, 0, 0}; default -> new int[] {-1, 0, 0}; };
    }

    static String drip(int len, int i) {
        String t;
        if (i == len - 1) t = "tip";
        else if (i == len - 2) t = "frustum";
        else if (i == 0) t = "base";
        else t = "middle";
        return "minecraft:pointed_dripstone[thickness=" + t + ",vertical_direction=down,waterlogged=false]";
    }

    /** Where a hidden light may go for a dark floor spot: above head height first, never inside a gate's box. */
    int[] lightSpot(int x, int y, int z) {
        int[][] tries = {{0, 2, 0}, {0, 3, 0}, {0, 1, 0}, {0, 4, 0}, {1, 2, 0}, {-1, 2, 0}, {0, 2, 1}, {0, 2, -1}, {0, 0, 0}};
        for (int[] t : tries) {
            int xx = x + t[0], yy = y + t[1], zz = z + t[2];
            // Never in the rockfall's cells: they stay plain air for a player with access and plain rock for one without.
            if (plan.get(xx, yy, zz).equals(Blocks.AIR) && !inGateBox(xx, yy, zz) && !plan.inRockfall(xx, yy, zz)) return new int[] {xx, yy, zz};
        }
        return null;
    }

    boolean inGateBox(int x, int y, int z) {
        int[] g = plan.gate;
        return g != null && x >= g[0] + GateDesign.A0 && x <= g[0] + GateDesign.A1 && y >= g[1] + GateDesign.V0
            && y <= g[1] + GateDesign.V1 && z >= g[2] + GateDesign.D0 && z <= g[2] + GateDesign.D1;
    }

    // ---------------------------------------------------------------------------------------------------------------

    double hash(int x, int y, int z, int salt) {
        long h = Noise.mix(seed * 0x9E37L + salt * 0x632BL + x * 0x85157AF5L + y * 0x1F1F1F1FL + z * 0x6A09E667L);
        return (h >>> 11) * 0x1.0p-53;
    }

    static String mc(String n) { return n.startsWith("minecraft:") ? n : "minecraft:" + n; }

    static final java.util.Set<String> AXIS_BLOCKS = java.util.Set.of("basalt", "polished_basalt", "bone_block", "hay_block",
        "quartz_pillar", "purpur_pillar", "bamboo_block", "stripped_bamboo_block", "deepslate", "muddy_mangrove_roots",
        "iron_chain", "creaking_heart");

    /** True when the block has an axis to set: logs, wood, hyphae and stems (not mushroom_stem) and a few pillars. */
    public static boolean hasAxis(String n) {
        String b = mc(n).substring("minecraft:".length());
        int i = b.indexOf('[');
        if (i >= 0) b = b.substring(0, i);
        if (b.equals("mushroom_stem")) return false;
        return b.endsWith("_log") || b.endsWith("_wood") || b.endsWith("_hyphae") || b.endsWith("_stem") || AXIS_BLOCKS.contains(b);
    }

    /** A trunk block standing upright: axis=y when the block has an axis, as named otherwise (mushroom_stem has none). */
    public static String upright(String n) { return n.contains("[") || !hasAxis(n) ? mc(n) : mc(n) + "[axis=y]"; }

    static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }

    static int clampI(int v, int a, int b) { return Math.max(a, Math.min(b, v)); }

    static double smooth(double t) { return t * t * (3 - 2 * t); }
    // ---------------------------------------------------------------------------------------------------------------
    // Round 6: the Lookout and the Map Room

    int[] lookoutAt, poolAt, lookoutFrom;

    /**
     * A short spur from one of the pads to a raised shelf at the cavern's edge, looking back across it. The spur climbs no
     * faster than the routes do and stays clear of every other route; the shelf's rim gets the cavern's usual lips.
     */
    /** A spur may leave a route only where the route is level for five blocks around, so the join has no step. */
    boolean flatRoute(int x, int z) {
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            int xx = x + dx, zz = z + dz;
            if (xx < 0 || zz < 0 || xx >= W || zz >= D || dx * dx + dz * dz > 25) continue;
            if (kind[xx][zz] == 2 && floor[xx][zz] != floor[x][z]) return false;
        }
        return true;
    }

    boolean spurCheck;

    void lookout(int[][] pads, int[] hs, double R) {
        double start = rng.nextDouble() * Math.PI * 2;
        java.util.Map<String, Integer> why = new java.util.TreeMap<>();
        // Three passes: the preferred placement, then looser ones (shorter or longer spur, closer to the pads, a tighter
        // berth past other paths) so every seed still gets a lookout. All three keep the same safety rules for the spur itself.
        // Round 7: a fourth pass, the widest again, lets the platform sit up to two below the highest ground within three
        // blocks, where no spur on the seed can reach the top. That ground is a slope beside it, never a pit around it.
        for (int pass = 0; pass < 4 && lookoutAt == null; pass++)
        for (int i = 0; i < 48 && lookoutAt == null; i++) {
            boolean loose = pass >= 1, widest = pass >= 2;
            double a = start + i * (Math.PI * 2 / 48);
            double ca = Math.cos(a), sa = Math.sin(a);
            if (ca > (widest ? 0.8 : 0.55)) continue; // the east side belongs to the passage mouth
            // Off to one side of the loops: well away from the arrival, the gate and their views of each other.
            boolean nearAnchor = false;
            for (int k = 0; k < 2; k++) {
                double ak = Math.atan2(pads[k][1] - cz, pads[k][0] - cx);
                if (Math.abs(Math.atan2(Math.sin(a - ak), Math.cos(a - ak))) < (widest ? 0.4 : loose ? 0.5 : 0.75)) nearAnchor = true;
            }
            if (nearAnchor) continue;
            for (double nr = 0.80; nr >= (widest ? 0.42 : loose ? 0.50 : 0.60) && lookoutAt == null; nr -= 0.04) {
                double ra = radiusAt(a) * nr;
                int lx = (int) Math.round(cx + ca * ra), lz = (int) Math.round(cz + sa * ra);
                if (lx < 6 || lz < 6 || lx >= W - 6 || lz >= D - 6 || kind[lx][lz] == 0 || !clearOfRoutes(lx, lz, 4)) { why.merge("spot", 1, Integer::sum); continue; }
                // Start from a pad or from a point on a route, whichever gives a spur about thirty long.
                List<int[]> starts = new ArrayList<>();
                for (int k = 0; k < pads.length; k++) starts.add(new int[] {pads[k][0], pads[k][1], hs[k], 1});
                for (int k = 0; k < pathPts.size(); k += 3) {
                    double[] q = pathPts.get(k);
                    int qx = (int) Math.round(q[0]), qz = (int) Math.round(q[1]);
                    if (q[2] < 3 && qx > 0 && qz > 0 && qx < W && qz < D && kind[qx][qz] == 2 && norm(qx, qz) < 0.8 && flatRoute(qx, qz)) starts.add(new int[] {qx, qz, floor[qx][qz], 0});
                }
                final int fx = lx, fz = lz;
                starts.removeIf(st -> { double d = Math.hypot(fx - st[0], fz - st[1]); return widest ? d < 14 || d > 54 : loose ? d < 18 || d > 48 : d < 24 || d > 42; });
                starts.sort((u, w) -> Double.compare(Math.abs(Math.hypot(fx - u[0], fz - u[1]) - 34), Math.abs(Math.hypot(fx - w[0], fz - w[1]) - 34)));
                if (starts.isEmpty()) { why.merge("dist", 1, Integer::sum); continue; }
                int local = 0;
                for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) if (kind[lx + dx][lz + dz] != 0) local = Math.max(local, floor[lx + dx][lz + dz]);
                int hL = -1;
                for (int[] st : starts.subList(0, Math.min(widest ? starts.size() : loose ? 24 : 8, starts.size()))) {
                    double best = Math.hypot(lx - st[0], lz - st[1]);
                    boolean clear = true;
                    for (double t = 0; t <= 1 && clear; t += 1.0 / best) {
                        double px = st[0] + (lx - st[0]) * t, pz = st[1] + (lz - st[1]) * t;
                        if (Math.hypot(px - st[0], pz - st[1]) < (widest ? 6 : loose ? 7 : 9)) continue;
                        if (norm(px, pz) > 0.95) clear = false;
                        for (int k = 0; k < pads.length && clear; k++) if (Math.hypot(px - pads[k][0], pz - pads[k][1]) < 12 && Math.hypot(pads[k][0] - st[0], pads[k][1] - st[1]) > 1) clear = false;
                        if (clear) for (double[] q : pathPts) if (q[2] < 3 && Math.hypot(px - q[0], pz - q[1]) < (widest ? 3.2 : loose ? 3.6 : 4.5) && Math.hypot(q[0] - st[0], q[1] - st[1]) > (widest ? 6 : loose ? 7 : 9)) { clear = false; break; }
                    }
                    if (!clear) { why.merge("chord", 1, Integer::sum); continue; }
                    // Round 7: higher. The ramp climbs one in three between level ends, so a spur of length L can rise
                    // about (L - 15) / 3; take all of it up to nine. The ceiling is laid later from the raised floor
                    // (CAVERN_HEAD over it at least), so the platform always keeps its headroom.
                    int cap = st[2] + Math.min(9, Math.max(0, ((int) best - 15) / 3));
                    int h = Math.min(cap, Math.max(local, st[2] + 9));
                    if (h < st[2] + (pass == 0 ? 5 : 3)) { why.merge("height", 1, Integer::sum); continue; }
                    // Never sunk: a platform below the ground around it is a pit with a ramp into it, and looks out on nothing.
                    if (h < local - (pass == 3 ? 2 : 0)) { why.merge("sunk", 1, Integer::sum); continue; }
                    spurCheck = true;
                    try { shapePath(new int[] {st[0], st[1]}, lx, lz, st[2], h); } catch (IllegalStateException e) { why.merge("path", 1, Integer::sum); continue; }
                    finally { spurCheck = false; }
                    hL = h;
                    lookoutFrom = new int[] {st[0], st[1]};
                    plan.facts.put("lookout above its start", h - st[2]);
                    plan.facts.put("lookout starts from", (st[3] == 1 ? "a pad" : "a route") + " at " + st[0] + " " + st[1]);
                    break;
                }
                if (hL < 0) continue;
                pad(lx, lz, 3, hL);
                if (garden != null) garden.accent(lx, lz, 3);
                lookoutAt = new int[] {lx, hL, lz};
                plan.targets.put("lookout", new int[] {lx, hL + 1, lz});
                plan.facts.put("lookout at", lx + "," + lz);
            }
        }
        if (lookoutAt == null) plan.facts.put("lookout", "none fitted " + why);
    }

    /**
     * The Lookout stands out over the cavern, away from the walls and their nests, so it carries its own light: a few of the
     * palette's nest lights set flush into the rim of its floor, where a player sees them on the way up.
     */
    void lookoutLamps() {
        if (lookoutAt == null) return;
        // Round 7: no light in the Lookout floor (it glared straight into the eye). Lanterns stand on the rail
        // instead, four at most and well apart, low and warm, lighting the floor without facing the player.
        int lx = lookoutAt[0], y = lookoutAt[1], lz = lookoutAt[2], set = 0;
        List<int[]> rail = new ArrayList<>();
        for (int x = lx - 6; x <= lx + 6; x++) for (int z = lz - 6; z <= lz + 6; z++) {
            if (x < 1 || z < 1 || x >= W - 1 || z >= D - 1 || kind[x][z] == 0 || floor[x][z] != y) continue;
            int top = -1;
            for (int yy = y + 1; yy <= y + 2; yy++) if (plan.get(x, yy, z).contains("_wall")) top = yy;
            if (top < 0 || !plan.get(x, top + 1, z).equals(Blocks.AIR) || inZone(x, top + 1, z) || plan.isProtected(x, top, z)) continue;
            rail.add(new int[] {x, top, z});
        }
        rail.sort((a, b) -> Double.compare(hash(a[0], 0, a[2], 41), hash(b[0], 0, b[2], 41)));
        List<int[]> put = new ArrayList<>();
        for (int[] r : rail) {
            if (put.size() >= 4) break;
            boolean close = false;
            for (int[] q : put) if (Math.hypot(q[0] - r[0], q[2] - r[2]) < 4.5) close = true;
            if (close) continue;
            plan.set(r[0], r[1] + 1, r[2], mc(Garden.PATH_LAMPS.isEmpty() ? "lantern" : Garden.PATH_LAMPS.get(0)) + "[hanging=false,waterlogged=false]");
            put.add(r);
            set++;
        }
        // Where the Lookout is a hill with no rail, two lanterns stand on its floor instead, two blocks or more in from
        // any wall and on level ground all round, so one never helps a player over a rail or off an edge.
        for (int x = lx - 3; x <= lx + 3 && set < 2; x++) for (int z = lz - 3; z <= lz + 3 && set < 2; z++) {
            double d = Math.hypot(x - lx, z - lz);
            if (d < 1.4 || d > 2.9 || kind[x][z] == 0 || floor[x][z] != y) continue;
            if (!plan.get(x, y + 1, z).equals(Blocks.AIR) || !plan.get(x, y + 2, z).equals(Blocks.AIR) || inZone(x, y + 1, z)) continue;
            boolean bad = false;
            for (int dx = -2; dx <= 2 && !bad; dx++) for (int dz = -2; dz <= 2 && !bad; dz++) {
                int nx = x + dx, nz = z + dz;
                boolean near = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
                if (near && (kind[nx][nz] == 0 || floor[nx][nz] != y)) bad = true;
                for (int yy = y + 1; yy <= y + 2 && !bad; yy++) {
                    String b = plan.get(nx, yy, nz);
                    if (b.contains("_wall") || (near && b.contains("lantern"))) bad = true;
                }
            }
            for (int[] q : put) if (Math.hypot(q[0] - x, q[2] - z) < 3) bad = true;
            if (bad) continue;
            plan.set(x, y + 1, z, mc(Garden.PATH_LAMPS.isEmpty() ? "lantern" : Garden.PATH_LAMPS.get(0)) + "[hanging=false,waterlogged=false]");
            put.add(new int[] {x, y, z});
            set++;
        }
        plan.facts.put("lookout lamps", set);
    }

    /**
     * Round 8: hidden light blocks just under the roof on a staggered grid, skipped where the light zones are calm, so
     * the roof of a dark-stone cave reads as rock and not as a black void (accessibility review, round 7). Light blocks
     * are invisible and have no collision. Palette key {@code ceiling-wash}; 0 or absent leaves the roof as before.
     */
    void ceilingWash() {
        if (garden == null || Garden.CEILING_WASH <= 0) return;
        int g = (int) Math.round(Garden.CEILING_GAP), set = 0;
        for (int x = 2; x < W - 2; x++) for (int z = 2; z < D - 2; z++) {
            if (kind[x][z] != 1 && kind[x][z] != 2) continue;
            // A staggered grid, so the wash never lines up into rows.
            if (Math.floorMod(x + (Math.floorMod(z / g, 2) == 1 ? g / 2 : 0), g) != 0 || Math.floorMod(z, g) != 0) continue;
            if (garden.glow(x, z) < 0.25) continue; // calm stretches keep their dimmer roof
            for (int y = Math.min(H - 2, ceil[x][z] + 4); y >= floor[x][z] + 6; y--) {
                if (!plan.get(x, y, z).equals(Blocks.AIR) || Blocks.passable(plan.get(x, y + 1, z)) || plan.get(x, y + 1, z).equals(Blocks.AIR)) continue;
                if (inZone(x, y, z) || plan.isProtected(x, y, z)) break;
                plan.set(x, y, z, "minecraft:light[level=" + Garden.CEILING_WASH + ",waterlogged=false]");
                set++;
                break;
            }
        }
        plan.facts.put("ceiling wash lights", set);
    }

    /**
     * Round 7: lanterns standing on the ground beside the paths, spaced by the light zones (closer in a bright grove,
     * wider in a calm stretch), so walkways carry light a player can see. Never beside a lip, a flare or anything a
     * lantern could help a player climb onto, never in a clear zone, a gate box, the hidden side or water.
     */
    void pathLamps() {
        if (garden == null || Garden.PATH_LAMPS.isEmpty()) return;
        List<int[]> cand = new ArrayList<>();
        for (int x = 3; x < W - 3; x++) for (int z = 3; z < D - 3; z++) {
            if ((kind[x][z] != 1 && kind[x][z] != 2) || garden.paved[x][z] || garden.edgeD == null) continue;
            if (garden.edgeD[x][z] < 0.8 || garden.edgeD[x][z] > 2.4) continue;
            int f = floor[x][z];
            String at = plan.get(x, f + 1, z);
            if (!(at.equals(Blocks.AIR) || (Blocks.passable(at) && !at.contains("half=") && !Blocks.water(at)))) continue;
            if (!plan.get(x, f + 2, z).equals(Blocks.AIR) || !isRock(x, f, z) || Blocks.water(plan.get(x, f, z))) continue;
            if (inZone(x, f + 1, z) || inZone(x, f + 2, z) || inGateBox(x, f + 1, z) || plan.isProtected(x, f, z)) continue;
            if (plan.inRockfall(x, f + 1, z) || plan.inNiche(x, f + 1, z)) continue;
            boolean bad = false;
            for (int dx = -2; dx <= 2 && !bad; dx++) for (int dz = -2; dz <= 2 && !bad; dz++) {
                int nx = x + dx, nz = z + dz;
                if (kind[nx][nz] == 0) { if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) bad = true; continue; }
                // Level all round it, so standing on a lantern never sets up a drop of two.
                if (Math.abs(floor[nx][nz] - f) > (Math.abs(dx) <= 1 && Math.abs(dz) <= 1 ? 0 : 1)) bad = true;
                for (int yy = f + 1; yy <= f + 3 && !bad; yy++) {
                    String b = plan.get(nx, yy, nz);
                    // A post lantern is two blocks tall: a one-block stub within two cells is a step onto its top (seed 20276967).
                    if (Garden.LAMP_POST != null && yy == f + 1 && floor[nx][nz] <= f && !b.equals(Blocks.AIR) && !Blocks.passable(b)) bad = true;
                    if (b.contains("_wall") || b.contains("_fence") || b.contains("lantern") || (Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && yy >= f + 2 && !b.equals(Blocks.AIR) && !Blocks.passable(b))) bad = true;
                }
                if (Blocks.water(plan.get(nx, floor[nx][nz], nz)) || Blocks.water(plan.get(nx, floor[nx][nz] + 1, nz))) bad = true;
            }
            if (!bad) cand.add(new int[] {x, z});
        }
        cand.sort((a, b) -> Double.compare(hash(a[0], 0, a[1], 47), hash(b[0], 0, b[1], 47)));
        List<int[]> put = new ArrayList<>();
        for (int[] c : cand) {
            double gap = Garden.LAMP_GAP * (1.45 - 0.9 * garden.glow(c[0], c[1]));
            boolean close = false;
            for (int[] q : put) if (Math.hypot(q[0] - c[0], q[1] - c[1]) < gap) { close = true; break; }
            if (close) continue;
            int f = floor[c[0]][c[1]];
            String lamp = Garden.PATH_LAMPS.get((int) (hash(c[0], 1, c[1], 48) * Garden.PATH_LAMPS.size()));
            if (Garden.LAMP_POST != null) {
                // Round 8: a lantern on a fence post, its light up at eye level where it lights the path and not the
                // ground under it; a fence is 1.5 high, so nobody steps or jumps up onto the lantern.
                if (!plan.get(c[0], f + 3, c[1]).equals(Blocks.AIR)) continue;
                plan.set(c[0], f + 1, c[1], mc(Garden.LAMP_POST) + "[east=false,north=false,south=false,waterlogged=false,west=false]");
                plan.set(c[0], f + 2, c[1], mc(lamp) + "[hanging=false,waterlogged=false]");
            } else plan.set(c[0], f + 1, c[1], mc(lamp) + "[hanging=false,waterlogged=false]");
            put.add(c);
        }
        plan.facts.put("path lanterns", put.size());
    }

    int[] mapRoomBox; // x0, z0, x1, z1, floor, top
    final List<String[]> mapCells = new ArrayList<>();

    /**
     * A vaulted room at the north end of the passage's second stretch, west of the crevice and so outside the protected
     * side. Its north wall carries a map of the caverns, drawn later once everything else is in place.
     */
    void mapRoom(int bx, int zA, int fM) {
        // Round 7: wider and deeper where it fits (up to 24 by 11), so the map on its wall can be bigger.
        // Width comes first: a wide room a few blocks further north beats a narrow one close by.
        for (int west : new int[] {20, 17, 14, 11, 8}) for (int shift = 0; shift <= 14; shift++) {
            int x0 = bx - west, x1 = bx + 3, z1 = zA - 14 - shift, z0 = z1 - (west >= 14 ? 10 : 8);
            if (x0 < 3 || z0 < 4) continue;
            boolean ok = true;
            for (int x = x0 - 2; x <= x1 + 3 && ok; x++) for (int z = z0 - 2; z <= z1 + 1 && ok; z++)
                if (kind[x][z] != 0 && !(kind[x][z] == 3 && Math.abs(x - bx) <= 3)) ok = false;
            if (!ok) continue;
            if (shift > 0) tube(new double[][] {{bx, zA - 12}, {bx, z1 + 1}}, 1.5, fM, fM);
            int top = fM + 11;
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                // A barrel vault: full height down the middle, lower at the sides.
                double e = Math.abs(x - (x0 + x1) / 2.0) / ((x1 - x0) / 2.0 + 0.5);
                int c = fM + 10 + (int) Math.round(3 * Math.sqrt(Math.max(0, 1 - e * e)));
                kind[x][z] = 3; floor[x][z] = fM; ceil[x][z] = c;
                for (int y = fM + 1; y <= c; y++) plan.set(x, y, z, Blocks.AIR);
            }
            mapRoomBox = new int[] {x0, z0, x1, z1, fM, top};
            plan.targets.put("map room", new int[] {(x0 + x1) / 2, fM + 1, z1 - 2});
            plan.facts.put("map room", (x1 - x0 + 1) + " by " + (z1 - z0 + 1));
            return;
        }
        plan.facts.put("map room", "none fitted");
    }

    /** Draws the map on the room's north wall and keeps the floor in front of it clear. Runs after all dressing. */
    /**
     * Blocks of the map wall and its lanterns. They are the same in every cave on purpose: one legend everywhere.
     * Round 8: the map reads by shape and by light and dark, so it holds up for every kind of color vision. Dark rock,
     * mid gray open floor, pale paths, a framed edge, and marks drawn as shapes: the gate as bars (one per world, in its
     * glass color), the start as a black ring, the lookout as a black triangle and you are here as a yellow cross.
     */
    public static final java.util.Set<String> MAP_LEGEND;
    static {
        java.util.Set<String> m = new java.util.HashSet<>(java.util.Set.of("polished_blackstone", "tuff", "smooth_stone", "bamboo_block",
            "prismarine", "black_concrete", "yellow_concrete", "lantern"));
        for (String c : GateDesign.GLASS) m.add(c + "_concrete");
        MAP_LEGEND = java.util.Set.copyOf(m);
    }

    void drawMap() {
        if (mapRoomBox == null) return;
        int x0 = mapRoomBox[0], z0 = mapRoomBox[1], x1 = mapRoomBox[2], fM = mapRoomBox[4];
        int wz = z0 - 1, mw = x1 - x0 - 1, mh = 8, mx0 = x0 + 1, my0 = fM + 2;
        // What the map covers: everything open on the public side of the crevice.
        int minX = W, maxX = 0, minZ = D, maxZ = 0;
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++)
            if (kind[x][z] != 0 && !plan.isProtected(x, fM, z)) { minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z); }
        String rock = mc("polished_blackstone"), open = mc("tuff"), path = mc("smooth_stone"), water = mc("prismarine"),
            frame = mc("bamboo_block"), mark = mc("black_concrete"), here = mc("yellow_concrete"),
            gate = mc((gateGlass == null ? "white" : gateGlass) + "_concrete");
        int[] pool = poolAt == null ? null : new int[] {poolAt[0], 0, poolAt[1]};
        String[][] px = new String[mw][mh];
        for (int i = 0; i < mw; i++) for (int j = 0; j < mh; j++) {
            // Pixel (i, j) covers a patch of the caverns; north is up, east to the right, as the viewer faces north.
            double sx0 = minX + (maxX - minX + 1) * i / (double) mw, sx1 = minX + (maxX - minX + 1) * (i + 1) / (double) mw;
            double sz1 = maxZ + 1 - (maxZ - minZ + 1) * j / (double) mh, sz0 = maxZ + 1 - (maxZ - minZ + 1) * (j + 1) / (double) mh;
            if (pool != null && pool[0] >= sx0 && pool[0] < sx1 && pool[2] >= sz0 && pool[2] < sz1) { px[i][j] = water; continue; }
            int total = 0, cave = 0, route = 0;
            for (int sx = (int) Math.floor(sx0); sx < sx1; sx++) for (int sz = (int) Math.floor(sz0); sz < sz1; sz++) {
                if (sx < 0 || sz < 0 || sx >= W || sz >= D) continue;
                total++;
                if (kind[sx][sz] == 0 || plan.isProtected(sx, fM, sz)) continue;
                cave++;
                if (kind[sx][sz] == 2 || kind[sx][sz] == 3) route++;
            }
            px[i][j] = cave * 3 < total ? rock : route * 4 >= cave ? path : open;
        }
        // Marks, drawn least important first so you are here always shows whole.
        int gw = Math.max(1, gateWorld);
        int[][] gateShape = new int[gw][];
        for (int k = 0; k < gw; k++) gateShape[k] = new int[] {k - (gw - 1) / 2, 0};
        Object[][] marks = {
            {plan.targets.get("gate"), gateShape, gate},
            {plan.targets.get("lookout"), new int[][] {{-1, 0}, {0, 0}, {1, 0}, {0, 1}}, mark},
            {plan.targets.get("spawn"), new int[][] {{-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}}, mark},
            {plan.targets.get("map room"), new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}, here}};
        int marked = 0;
        // Round 8: each mark keeps a one-cell ring of open ground round it, so a dark mark never runs into dark rock and
        // two marks never touch. A mark whose spot is taken moves to the nearest free spot, at most three cells away.
        boolean[][] taken = new boolean[mw][mh];
        for (Object[] m : marks) {
            int[] t = (int[]) m[0];
            if (t == null) continue;
            int[][] shape = (int[][]) m[1];
            int ci0 = (int) Math.floor((t[0] - minX) * (double) mw / (maxX - minX + 1));
            int cj0 = (int) Math.floor((maxZ + 1 - t[2]) * (double) mh / (maxZ - minZ + 1));
            int ci = -1, cj = -1;
            search:
            for (int r = 0; r <= 3; r++) for (int di = -r; di <= r; di++) for (int dj = -r; dj <= r; dj++) {
                if (Math.max(Math.abs(di), Math.abs(dj)) != r) continue;
                int a = ci0 + di, c = cj0 + dj;
                boolean ok = true;
                for (int[] d : shape) {
                    int i = a + d[0], j = c + d[1];
                    // Inside the frame with room for the ring, and clear of every earlier mark and its ring.
                    if (i < 1 || j < 1 || i > mw - 2 || j > mh - 2 || taken[i][j]) { ok = false; break; }
                }
                if (ok) { ci = a; cj = c; break search; }
            }
            if (ci < 0) { ci = Math.max(1, Math.min(mw - 2, ci0)); cj = Math.max(1, Math.min(mh - 2, cj0)); }
            java.util.Set<Long> cells = new java.util.HashSet<>();
            for (int[] d : shape) cells.add((long) (ci + d[0]) * 1000 + cj + d[1]);
            for (int[] d : shape) for (int ri = -1; ri <= 1; ri++) for (int rj = -1; rj <= 1; rj++) {
                int i = ci + d[0] + ri, j = cj + d[1] + rj;
                if (i < 0 || j < 0 || i >= mw || j >= mh) continue;
                taken[i][j] = true;
                if (!cells.contains((long) i * 1000 + j) && px[i][j].equals(rock)) px[i][j] = open;
            }
            for (int[] d : shape) px[ci + d[0]][cj + d[1]] = (String) m[2];
            marked++;
        }
        plan.facts.put("map marks", marked);
        mapCells.clear();
        for (int i = -1; i <= mw; i++) for (int j = -1; j <= mh; j++) {
            String c = i < 0 || j < 0 || i == mw || j == mh ? frame : px[i][j];
            mapCells.add(new String[] {String.valueOf(mx0 + i), String.valueOf(my0 + j), c});
        }
        for (String[] m : mapCells) plan.set(Integer.parseInt(m[0]), Integer.parseInt(m[1]), wz, m[2]);
        // The floor in front of the map stays open: nothing hanging, nothing planted.
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z0 + 2; z++) for (int y = fM + 1; y <= ceil[x][z]; y++) {
            String b = plan.get(x, y, z);
            if (!b.equals(Blocks.AIR) && (Blocks.passable(b) || Blocks.name(b).equals("pointed_dripstone"))) plan.set(x, y, z, Blocks.AIR);
        }
        plan.clearZones.add(new int[] {x0, fM + 1, z0, x1, fM + 9, z0 + 2});
        int lx = (x0 + x1) / 2;
        for (int x : new int[] {x0 + 2, x1 - 2}) {
            int c = ceil[x][z0 + 4];
            plan.set(x, c, z0 + 4, mc("lantern") + "[hanging=true,waterlogged=false]");
        }
        // Round 7: the room grew to as much as 24 by 11, and the two ceiling lanterns hang ten blocks up. Lanterns stand on
        // the floor along the side and south walls, about every six blocks, so the room is lit by light a player can see.
        int lamps = 0;
        int z1 = mapRoomBox[3];
        List<int[]> spots = new ArrayList<>();
        // Round 8: the map's marks no longer glow (they read by shape and contrast), so the first side lanterns move a
        // block closer to the map, four blocks out from its wall: near enough to light it, far enough not to glare on it.
        for (int z = z0 + 3; z <= z1; z += 5) { spots.add(new int[] {x0, z}); spots.add(new int[] {x1, z}); }
        for (int x = x0 + 4; x <= x1 - 4; x += 6) spots.add(new int[] {x, z1});
        for (int[] q : spots) {
            int fy = floor[q[0]][q[1]];
            if (kind[q[0]][q[1]] == 0 || Math.abs(fy - fM) > 1 || !open(q[0], fy + 1, q[1]) || !open(q[0], fy + 2, q[1])) continue;
            // Level ground all round, as for path lanterns, so the lantern's top is never a step toward a drop.
            boolean level = true;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                if (kind[q[0] + dx][q[1] + dz] != 0) {
                    String under = plan.get(q[0] + dx, fy, q[1] + dz);
                    // The floor block itself must be solid: a dip with a sea pickle in it is lower than the floor map says.
                    if (floor[q[0] + dx][q[1] + dz] != fy || under.equals(Blocks.AIR) || Blocks.passable(under)) level = false;
                }
            if (!level) continue;
            if (Blocks.passable(plan.get(q[0], fy + 2, q[1]))) plan.set(q[0], fy + 2, q[1], Blocks.AIR); // a plant there gives way
            plan.set(q[0], fy + 1, q[1], mc("lantern") + "[hanging=false,waterlogged=false]");
            lamps++;
        }
        plan.facts.put("map room lamps", lamps);
        plan.labels.add(new CavePlan.Label(lx + 0.5, my0 + mh + 1.6, z0 + 0.6, "Map of the caverns"));
        plan.labels.add(new CavePlan.Label(lx + 0.5, fM + 1.4, z0 + 3.5, "You are here: the yellow cross"));
        plan.labels.add(new CavePlan.Label(lx + 0.5, my0 - 0.9, z0 + 0.6, "Ring: start   Triangle: lookout   Bars: the gate, one per world"));
        plan.facts.put("map", mw + " by " + mh + " on the north wall");
    }

    /** Air, or a small plant a lantern can stand in place of. */
    boolean open(int x, int y, int z) {
        String b = plan.get(x, y, z);
        return b.equals(Blocks.AIR) || (Blocks.passable(b) && !b.contains("lantern") && !b.contains("water") && !b.contains("dripstone"));
    }

}
