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
    final int[][] floor = new int[W][D], ceil = new int[W][D];
    /** 0 rock, 1 cavern, 2 pad or path (shaped), 3 tunnel, 4 chamber two. */
    final byte[][] kind = new byte[W][D];
    final List<double[]> pathPts = new ArrayList<>();   // x, z, radius kept clear
    final int[] bandEdges;

    double cx, cz, radiusBase, veinScale;
    double[] lobeA, lobeW, lobeR;
    double[][] domes; // x, z, height, sigma

    private CaveGen(long seed, Palette pal, int w, int h, int d) {
        this.seed = seed;
        this.pal = pal;
        this.plan = new CavePlan(w, h, d, seed, pal.id());
        rng = new Random(Noise.mix(seed));
        n1 = new Noise(seed); n2 = new Noise(seed * 31 + 7); n3 = new Noise(seed * 131 + 11); n4 = new Noise(seed * 977 + 3);
        bandEdges = new int[64];
        int at = 0;
        for (int i = 0; i < bandEdges.length; i++) { at += 2 + rng.nextInt(5); bandEdges[i] = at; }
    }

    public static CavePlan generate(long seed, Palette pal) {
        CaveGen g = new CaveGen(seed, pal, W, H, D);
        g.build();
        return g.plan;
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
            double base = 2.5 + 2.5 * n1.fbm(x / 26.0, z / 26.0, 3);
            double wallness = clamp((dn - 0.5) / 0.4, 0, 1);
            double v = wallness * ledgeAmp * (0.55 + 0.45 * n2.fbm(x / 18.0, z / 18.0, 2));
            boolean ramp = n3.get(x / 14.0, z / 14.0) > 0.25;
            double t = ramp ? v : Math.floor(v / step) * step;
            floor[x][z] = FB + (int) Math.round(Math.max(0, base) + t);
        }
        double R = radiusBase;
        int[] spawn = {(int) Math.round(cx - 0.70 * R), (int) cz};
        int[] gate = {(int) cx, (int) Math.round(cz - 0.66 * R)};
        int[] mouth = {(int) Math.round(cx + 0.78 * R), (int) cz};
        int[] way = {(int) cx + rng.nextInt(9) - 4, (int) Math.round(cz + 0.42 * R)};
        double poolAng = rng.nextDouble() * Math.PI * 0.8 + Math.PI * 0.1;
        int[] pool = {(int) Math.round(cx + Math.cos(poolAng) * 0.25 * R), (int) Math.round(way[1] + 4 + Math.sin(poolAng) * 0.15 * R)};
        pool[1] = Math.min(pool[1], (int) Math.round(cz + 0.6 * R));

        int fS = padHeight(spawn), fG = padHeight(new int[] {gate[0], gate[1] + 3}), fM = padHeight(mouth), fW = padHeight(way), fP = fW;
        shapePath(spawn, gate[0], gate[1] + 3, fS, fG);
        shapePath(spawn, way[0], way[1], fS, fW);
        shapePath(way, mouth[0], mouth[1], fW, fM);
        if (Math.hypot(pool[0] - way[0], pool[1] - way[1]) > 15) shapePath(way, pool[0], pool[1], fW, fP);
        // The passage's first stretch is a route too, out past the cavern's east wall at the mouth's height.
        int eastEdge = mouth[0];
        for (int x = mouth[0]; x < W; x++) for (int z = (int) cz - 3; z <= cz + 3; z++) if (kind[x][z] == 1) eastEdge = Math.max(eastEdge, x);
        shapePath(mouth, eastEdge + 3, (int) cz, fM, fM);
        pad(spawn[0], spawn[1], 8, fS);
        pad(gate[0], gate[1] + 3, 8, fG);
        pad(mouth[0], mouth[1], 5, fM);
        pad(way[0], way[1], 5, fW);
        pad(pool[0], pool[1], 6, fP);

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

        // Connector, crevice and the second chamber.
        int bx = passage(mouth, fM);
        landmark(lm, lmR);
        columns(lm, lmR);
        fillRock();
        lips();
        pool(pool, fP);
        placeGate(gate, fG);
        markers(spawn, fS, gate, fG, mouth, fM);
        decorate();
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
            if (dist <= r) { floor[x][z] = f; kind[x][z] = (byte) Math.max(kind[x][z], 2); }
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
        double bend = (rng.nextDouble() - 0.5) * 0.3 * len;
        double[][] pts = new double[n + 1][2];
        int[] hs = new int[n + 1];
        double nx = -(tz - from[1]) / len, nz = (tx - from[0]) / len;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, s = Math.sin(Math.PI * t) * bend;
            pts[i][0] = from[0] + (tx - from[0]) * t + nx * s;
            pts[i][1] = from[1] + (tz - from[1]) * t + nz * s;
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
        // Path cells take the nearest sample's height; shoulders come up to within one step.
        int minX = (int) Math.floor(Math.min(from[0], tx) - Math.abs(bend) - 5), maxX = (int) Math.ceil(Math.max(from[0], tx) + Math.abs(bend) + 5);
        int minZ = (int) Math.floor(Math.min(from[1], tz) - Math.abs(bend) - 5), maxZ = (int) Math.ceil(Math.max(from[1], tz) + Math.abs(bend) + 5);
        for (int x = Math.max(1, minX); x <= Math.min(W - 2, maxX); x++) for (int z = Math.max(1, minZ); z <= Math.min(D - 2, maxZ); z++) {
            double best = 1e9; int bi = -1;
            for (int i = 0; i <= n; i++) { double dd = Math.hypot(x - pts[i][0], z - pts[i][1]); if (dd < best) { best = dd; bi = i; } }
            if (best <= 1.6) { floor[x][z] = hs[bi]; kind[x][z] = (byte) Math.max(kind[x][z], 2); }
            else if (best <= 3.2 && kind[x][z] != 0) floor[x][z] = Math.max(floor[x][z], hs[bi] - 1);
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
        tube(new double[][] {{mouth[0], zA}, {bx, zA}}, 1.5, fM, fM);
        tube(new double[][] {{bx, zA}, {bx, zA - 12}}, 1.5, fM, fM);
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
        // Roots hang into the niche from its roof, so the dead end reads as old and natural.
        for (int z = zc; z <= zc + 1; z++) plan.set(bx + 3, fM + HEAD, z, "minecraft:hanging_roots[waterlogged=false]");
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
            double rr = r + 0.35 * n4.get(p[0] / 3.0, p[1] / 3.0);
            for (int x = (int) Math.floor(p[0] - rr - 1); x <= p[0] + rr + 1; x++) for (int z = (int) Math.floor(p[1] - rr - 1); z <= p[1] + rr + 1; z++) {
                if (x < 1 || z < 1 || x >= W - 1 || z >= D - 1 || Math.hypot(x - p[0], z - p[1]) > Math.max(1.1, rr)) continue;
                if (kind[x][z] == 1 || kind[x][z] == 2) continue; // the cavern side keeps its own floor
                if (kind[x][z] == 3 && floor[x][z] != hs[i]) continue;
                // An arched roof: full width up to six over the floor, then narrowing to a ridge two to four higher.
                double dd = Math.hypot(x - p[0], z - p[1]) / Math.max(1.1, rr);
                int ridge = hs[i] + HEAD + 2 + (int) Math.round(1 + n3.get(x / 4.0, z / 4.0));
                int top = hs[i] + HEAD + (int) Math.floor((ridge - hs[i] - HEAD) * Math.sqrt(Math.max(0, 1 - dd * dd)));
                kind[x][z] = 3; floor[x][z] = hs[i]; ceil[x][z] = Math.max(ceil[x][z], top);
                for (int y = hs[i] + 1; y <= ceil[x][z]; y++) plan.set(x, y, z, Blocks.AIR);
                // Pockets in the walls above head height, so the sides aren't flat.
                for (int y = hs[i] + HEAD + 1; y <= ridge; y++) {
                    if (n1.get(x / 3.0, y / 2.5, z / 3.0) < 0.25) continue;
                    for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int ox = x + o[0], oz = z + o[1];
                        if (ox > 0 && oz > 0 && ox < W - 1 && oz < D - 1 && kind[ox][oz] == 0 && plan.isVoid(ox, y, oz)) plan.set(ox, y, oz, Blocks.AIR);
                    }
                }
            }
        }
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
                double t = (Math.max(y, top + 7) - f) / (double) Math.max(1, c - f);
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
                double t = 0.5 + 0.5 * n2.get(x / 5.0, y / 5.0, z / 5.0);
                plan.set(x, y - 1, z, mc(Palette.pick(pal.floor(), clamp(t + 0.15 * (hash(x, y, z, 1) - 0.5), 0, 0.999))));
            }
    }

    boolean isRock(int x, int y, int z) {
        String s = plan.get(x, y, z);
        return !s.equals(CavePlan.VOID) && !Blocks.passable(s) && !s.contains("_wall");
    }

    String rockAt(int x, int y, int z) {
        double yy = y + 4 * n3.fbm(x / 22.0, z / 22.0, 2) + 1.5 * n1.get(x / 7.0, y / 7.0, z / 7.0) + 20;
        int band = 0;
        while (band < bandEdges.length - 1 && bandEdges[band] < yy) band++;
        String s = pal.strata().get(band % pal.strata().size());
        if (pal.veins() != null && Math.abs(n2.get(x / veinScale, y / (veinScale * 0.8), z / veinScale)) < 0.016) return pal.veins();
        double hsh = hash(x, y, z, 2);
        double acc = 0;
        for (var e : pal.speckle().entrySet()) { acc += e.getValue(); if (hsh < acc) return e.getKey(); }
        if (Math.abs(n4.get(x / 6.0, y / 2.5, z / 6.0)) < 0.025) {
            double hr = hash(x, y, z, 3);
            acc = 0;
            for (var e : pal.rare().entrySet()) { acc += e.getValue() * 25; if (hr < acc) return e.getKey(); }
        }
        return s;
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

    String wall(boolean[][] lip, int x, int z, boolean low) {
        String n = side(lip, x, z - 1), s = side(lip, x, z + 1), e = side(lip, x + 1, z), w = side(lip, x - 1, z);
        boolean straight = (n.equals("low") && s.equals("low") && e.equals("none") && w.equals("none"))
            || (e.equals("low") && w.equals("low") && n.equals("none") && s.equals("none"));
        return mc(pal.lip()) + "[east=" + e + ",north=" + n + ",south=" + s + ",up=" + (!straight) + ",waterlogged=false,west=" + w + "]";
    }

    private String side(boolean[][] lip, int x, int z) { return x >= 0 && z >= 0 && x < W && z < D && lip[x][z] ? "low" : "none"; }

    /** A pool one block deep, set into a level plaza so water can't run anywhere. */
    void pool(int[] p, int f) {
        double r = 2.6 + rng.nextDouble() * 1.2;
        boolean pickles = pal.glow().containsKey("sea_pickle");
        int cells = 0;
        for (int x = p[0] - 5; x <= p[0] + 5; x++) for (int z = p[1] - 5; z <= p[1] + 5; z++) {
            double rr = r * (1 + 0.2 * n4.get(x / 2.0, z / 2.0));
            if (Math.hypot(x - p[0], z - p[1]) > rr) continue;
            boolean held = true;
            for (int[] dd : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = x + dd[0], nz = z + dd[1];
                if (Math.hypot(nx - p[0], nz - p[1]) > rr && (floor[nx][nz] < f || Blocks.passable(plan.get(nx, f, nz)))) held = false;
            }
            if (!held || floor[x][z] != f || !plan.get(x, f + 1, z).equals(Blocks.AIR)) continue;
            plan.set(x, f - 1, z, mc(pal.poolBed()));
            boolean pk = pickles && hash(x, f, z, 9) < 0.12 * pal.glow().get("sea_pickle");
            plan.set(x, f, z, pk ? "minecraft:sea_pickle[pickles=4,waterlogged=true]" : Blocks.WATER);
            cells++;
        }
        plan.facts.put("pool cells", cells);
        plan.clearZones.add(new int[] {p[0] - 5, f + 1, p[1] - 5, p[0] + 5, f + 3, p[1] + 5});
    }

    void placeGate(int[] gate, int f) {
        // Every world's gate gets its signature from the cave's seed; the preview's made-up world is called meadow.
        GateDesign.Blueprint bp = GateDesign.build(GateDesign.deal(seed, List.of("meadow")).get("meadow"));
        int gx = gate[0], gy = f + 1, gz = gate[1];
        for (int a = GateDesign.A0; a <= GateDesign.A1; a++) for (int v = GateDesign.V0; v <= GateDesign.V1; v++)
            for (int dd = GateDesign.D0; dd <= GateDesign.D1; dd++) plan.set(gx + a, gy + v, gz + dd, Blocks.AIR);
        for (GateDesign.Part p : bp.parts()) plan.set(gx + p.a(), gy + p.v(), gz + p.d(), p.data());
        plan.gate = new int[] {gx, gy, gz};
        plan.facts.put("gate signature", bp.signature().describe());
        plan.labels.add(new CavePlan.Label(gx + 0.5, gy + GateDesign.LABEL_V, gz + 0.5, "<green>Meadow"));
        // Clear in front (six), at the sides (three) and behind (six, so nothing hangs in view through the opening).
        plan.clearZones.add(new int[] {gx - 6, gy, gz - 7, gx + 6, gy + 12, gz + 7});
        plan.targets.put("gate", new int[] {gx, gy, gz + 3});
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

    void decorate() {
        double vines = pal.glow().getOrDefault("cave_vines", 0.0), weeping = pal.glow().getOrDefault("weeping_vines", 0.0);
        double lichen = pal.glow().getOrDefault("glow_lichen", 0.0), roots = pal.glow().getOrDefault("hanging_roots", 0.0);
        double spore = pal.glow().getOrDefault("spore_blossom", 0.0), rod = pal.glow().getOrDefault("end_rod", 0.0);
        double cluster = pal.glow().getOrDefault("amethyst_cluster", 0.0);
        List<String> glowBlocks = new ArrayList<>();
        for (String g : pal.glow().keySet()) if (Palette.SAFE_SOLID.contains(g)) glowBlocks.add(g);
        int vineCols = 0, drips = 0;
        for (int x = 1; x < plan.w - 1; x++) for (int z = 1; z < plan.d - 1; z++) {
            if (kind[x][z] == 0) continue;
            int f = floor[x][z];
            for (int y = plan.h - 2; y > f + 1; y--) {
                if (!plan.get(x, y, z).equals(Blocks.AIR) || !isRock(x, y + 1, z) || inZone(x, y, z)) continue;
                int room = y - (f + 6); // dripstone tips stay six blocks over the floor; vines, walked through, may hang two lower
                double cl = n2.get(x / 9.0, z / 9.0), hs = hash(x, y, z, 4);
                if (pal.dripstone() && n1.get(x / 4.0, z / 4.0) > 0.35 && hs < 0.22 && room >= 1) {
                    int len = Math.min(room, 1 + (int) (hash(x, y, z, 5) * 4));
                    plan.set(x, y + 1, z, "minecraft:dripstone_block");
                    for (int i = 0; i < len; i++) plan.set(x, y - i, z, drip(len, i));
                    drips++;
                } else if ((vines > 0 || weeping > 0) && cl > 0.12 && hs < 0.16 * Math.max(vines, weeping) && room >= 0) {
                    int len = Math.min(room + 2, 2 + (int) (12 * (0.5 + 0.5 * n3.get(x / 5.0, z / 5.0)) * (0.4 + 0.6 * hash(x, y, z, 6))));
                    boolean cave = vines >= weeping ? hash(x, y, z, 7) < 0.85 || weeping == 0 : hash(x, y, z, 7) < 0.15 && vines > 0;
                    for (int i = 0; i < len; i++) {
                        boolean tip = i == len - 1;
                        boolean berry = hash(x, y - i, z, 8) < 1 / 3.0;
                        String data = cave ? (tip ? "minecraft:cave_vines[age=25,berries=" + berry + "]" : "minecraft:cave_vines_plant[berries=" + berry + "]")
                            : (tip ? "minecraft:weeping_vines[age=25]" : "minecraft:weeping_vines_plant");
                        plan.set(x, y - i, z, data);
                    }
                    vineCols++;
                } else if (roots > 0 && cl < -0.3 && hs < 0.12 * roots && room >= 1) {
                    plan.set(x, y + 1, z, "minecraft:rooted_dirt");
                    plan.set(x, y, z, "minecraft:hanging_roots[waterlogged=false]");
                } else if (spore > 0 && hs < 0.004 * spore) {
                    plan.set(x, y, z, "minecraft:spore_blossom");
                } else if (rod > 0 && hs < 0.01 * rod && room >= 1) {
                    plan.set(x, y, z, "minecraft:end_rod[facing=down]");
                }
                break;
            }
        }
        // Walls: glowing lichen in patches, crystals on the walls above head height, and embedded glowing blocks.
        for (int y = 1; y < plan.h - 1; y++) for (int z = 1; z < plan.d - 1; z++) for (int x = 1; x < plan.w - 1; x++) {
            if (kind[x][z] == 0 || !plan.get(x, y, z).equals(Blocks.AIR) || inZone(x, y, z)) continue;
            String faces = faces(x, y, z);
            if (faces.isEmpty()) continue;
            double patch = n1.get(x / 6.0, y / 6.0, z / 6.0), hs = hash(x, y, z, 10);
            boolean overHead = y >= floor[x][z] + 7; // crystals stick out: keep them over the six clear blocks
            if (lichen > 0 && patch > 0.4 && hs < 0.55 * lichen) plan.set(x, y, z, "minecraft:glow_lichen[" + faces + "waterlogged=false]");
            else if (cluster > 0 && overHead && patch < -0.35 && hs < 0.2 * cluster) {
                String face = faces.substring(0, faces.indexOf('='));
                plan.set(x, y, z, "minecraft:amethyst_cluster[facing=" + opposite(face) + ",waterlogged=false]");
            } else if (!glowBlocks.isEmpty() && patch < -0.5 && hs < 0.04) {
                String face = faces.substring(0, faces.indexOf('='));
                int[] o = offset(face);
                String g = glowBlocks.get((int) (hash(x, y, z, 11) * glowBlocks.size()));
                if (hash(x, y, z, 12) < pal.glow().get(g) && isRock(x + o[0], y, z + o[2])) plan.set(x + o[0], y, z + o[2], mc(g));
            }
        }
        fungi();
        breathers();
        plan.facts.put("vine columns", vineCols);
        plan.facts.put("stalactites", drips);
    }

    /** Glowing mushroom shapes on open floor, off every route, too tall and thin to climb. */
    void fungi() {
        if (pal.fungusCap() == null) return;
        int want = 3 + rng.nextInt(6), made = 0;
        for (int tries = 0; tries < 400 && made < want; tries++) {
            int x = 2 + rng.nextInt(W - 4), z = 2 + rng.nextInt(D - 4);
            if (kind[x][z] != 1 || nearRoute(x, z, 4) || inZone(x, floor[x][z] + 1, z)) continue;
            int f = floor[x][z], stem = 7 + rng.nextInt(4); // the glowing underside stays six clear over the floor
            if (ceil[x][z] < f + stem + 4) continue;
            boolean ok = true;
            for (int dx = -4; dx <= 4 && ok; dx++) for (int dz = -4; dz <= 4 && ok; dz++) {
                int nx = x + dx, nz = z + dz;
                if (kind[nx][nz] == 0 || floor[nx][nz] > f + 1 || floor[nx][nz] < f - 1) ok = false;
                for (int y = f + 1; y <= f + stem + 2 && ok; y++) if (!plan.get(nx, y, nz).equals(Blocks.AIR)) ok = false;
            }
            if (!ok) continue;
            for (int y = f + 1; y <= f + stem; y++) plan.set(x, y, z, mc(pal.column().get(0)));
            int r = 1 + rng.nextInt(2);
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r + 1) continue;
                plan.set(x + dx, f + stem + 1, z + dz, mc(pal.fungusCap()));
                if ((dx != 0 || dz != 0) && hash(x + dx, f, z + dz, 13) < 0.5) plan.set(x + dx, f + stem, z + dz, mc(pal.fungusLight()));
            }
            plan.set(x, f + stem + 2, z, mc(pal.fungusCap()));
            made++;
        }
        plan.facts.put("glowing fungi", made);
    }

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
            if (plan.get(xx, yy, zz).equals(Blocks.AIR) && !inGateBox(xx, yy, zz)) return new int[] {xx, yy, zz};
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

    static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }

    static int clampI(int v, int a, int b) { return Math.max(a, Math.min(b, v)); }

    static double smooth(double t) { return t * t * (3 - 2 * t); }
}
