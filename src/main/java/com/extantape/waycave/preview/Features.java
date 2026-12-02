package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A cavern's signature: one large organic form grown from the cave's seed, named in the palette (signature: willow or
 * maple). The seed decides where it stands, how big it is and how it leans and branches, so no two caves share one.
 *
 * Both stand on open floor away from every route, gate, label and clear zone. Their trunks rise straight for at least
 * seven blocks over the highest floor near them, so nobody can climb them, and everything that spreads out (crown,
 * branches, tiers) starts nine or more blocks over any floor within its reach plus four. Hanging strands are soft and
 * walked through, and stop four blocks over the floor.
 *
 * Willow: a pale trunk that opens into an umbrella crown of leaves and moss, with long curtains of silver moss and glow
 * berries falling from its rim, and cool light set inside the crown so it seems to drip through the strands.
 *
 * Maple: a dark red trunk that twists as it rises, carrying tiers of fiery leaf clusters that narrow toward the top
 * (the Ember Bloom idea kept inside it: each tier glows from underneath, and embers drift from it in the game).
 */
public final class Features {
    private Features() {}

    record Site(int x, int z, int f, int top) {}

    static void grow(CaveGen g) {
        String kind = g.pal.signature();
        if (kind == null) return;
        Random rng = new Random(Noise.mix(g.seed * 0x51L + 17));
        boolean done = switch (kind) {
            case "willow" -> willow(g, rng);
            case "maple" -> maple(g, rng);
            case "greatcap" -> greatcap(g, rng);
            case "broadcrown" -> broadcrown(g, rng);
            default -> false;
        };
        g.plan.facts.put("signature", done ? kind : "none (no room)");
        Object at = g.plan.facts.get("signature center");
        if (done && at != null && g.plan.spawn != null) {
            String[] c = String.valueOf(at).split(",");
            double ax = -Math.sin(Math.toRadians(g.plan.spawnYaw)), az = Math.cos(Math.toRadians(g.plan.spawnYaw));
            double bx = Double.parseDouble(c[0].trim()) - g.plan.spawn[0], bz = Double.parseDouble(c[c.length - 1].trim()) - g.plan.spawn[2];
            double deg = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (ax * bx + az * bz) / (Math.hypot(ax, az) * Math.hypot(bx, bz) + 1e-9)))));
            g.plan.facts.put("signature off arrival axis (deg)", Math.round(deg));
        }
        if (done) g.plan.facts.remove("signature rejects");
    }

    /** An open spot for a trunk of radius tr whose spread reaches radius spread, with room for its height over it. */
    static Site site(CaveGen g, Random rng, double tr, double spread, int height) {
        String[] lm = String.valueOf(g.plan.facts.getOrDefault("landmark at", "-99,-99")).split(",");
        double lx = Double.parseDouble(lm[0]), lz = Double.parseDouble(lm[1]);
        Site best = null;
        double bestScore = -1;
        int[] why = new int[5];
        // First the preferred band, sampled; if nothing fits, every cell of the floor in turn, with a tighter (still
        // clear) berth from routes and the landmark. The scan is exhaustive, so a cave with any room left always gets one.
        for (int tries = 0; tries < 1500; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, r = (0.15 + rng.nextDouble() * 0.6) * g.radiusBase;
            int x = (int) Math.round(g.cx + Math.cos(a) * r), z = (int) Math.round(g.cz + Math.sin(a) * r);
            Site s = trySite(g, x, z, tr, spread, height, lx, lz, false, why);
            if (s != null) {
                double score = g.ceil[x][z] - s.f() - height + rng.nextDouble() * 6 + inView(g, x, z);
                if (score > bestScore) { bestScore = score; best = s; }
            }
            if (tries > 300 && best != null) break;
        }
        if (best == null) for (int x = 3; x < CaveGen.W - 3; x++) for (int z = 3; z < CaveGen.D - 3; z++) {
            Site s = trySite(g, x, z, tr, spread, height, lx, lz, true, why);
            if (s == null) continue;
            // Prefer height to spare, then the middle of the floor over its edges.
            double score = g.ceil[x][z] - s.f() - height - 6 * g.norm(x, z) + g.hash(x, 0, z, 61) * 2 + inView(g, x, z);
            if (score > bestScore) { bestScore = score; best = s; }
        }
        if (best == null) g.plan.facts.put("signature rejects", "kind=" + why[0] + " routes=" + why[1] + " ceiling=" + why[2] + " trunk=" + why[3] + " landmark=" + why[4]);
        return best;
    }

    /**
     * Round 8 (level-design and ux reviews): the signature tree belongs in the arrival view. A player arriving on the
     * spawn pad faces the way spawnYaw points (east, into the cavern); a site inside a 35 degree half-cone of that line, at least 14 blocks out,
     * scores up to 20 more, enough to beat extra headroom but never to override the checks in trySite.
     */
    static double inView(CaveGen g, int x, int z) {
        int[] sp = g.plan.spawn;
        if (sp == null) return 0;
        double ax = -Math.sin(Math.toRadians(g.plan.spawnYaw)), az = Math.cos(Math.toRadians(g.plan.spawnYaw)), bx = x - sp[0], bz = z - sp[2];
        double la = Math.hypot(ax, az), lb = Math.hypot(bx, bz);
        if (la < 1 || lb < 14) return 0;
        double cos = (ax * bx + az * bz) / (la * lb), lim = Math.cos(Math.toRadians(35));
        return cos <= lim ? 0 : 20 * (cos - lim) / (1 - lim);
    }

    static Site trySite(CaveGen g, int x, int z, double tr, double spread, int height, double lx, double lz, boolean wide, int[] why) {
        if (x < 3 || z < 3 || x >= CaveGen.W - 3 || z >= CaveGen.D - 3 || g.kind[x][z] != 1) { why[0]++; return null; }
        if (!g.clearOfRoutes(x, z, tr + (wide ? 1.5 : 3.5))) { why[1]++; return null; }
        if (Math.hypot(x - lx, z - lz) < spread * 0.5 + (wide ? 4 : 8)) { why[4]++; return null; }
        int f = g.floor[x][z], top = g.highestFloorNear(x, z, spread + 4);
        if (g.ceil[x][z] < Math.max(f + height, top + 9 + height / 3)) { why[2]++; return null; }
        if (!trunkRoom(g, x, z, tr, f)) { why[3]++; return null; }
        return new Site(x, z, f, top);
    }

    static boolean trunkRoom(CaveGen g, int x, int z, double tr, int f) {
        int r = (int) Math.ceil(tr) + 1;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int xx = x + dx, zz = z + dz;
            if (g.kind[xx][zz] == 0 || Math.abs(g.floor[xx][zz] - f) > 1) return false;
            for (int y = f + 1; y <= f + 8; y++) if (!g.plan.get(xx, y, zz).equals(Blocks.AIR) || g.inZone(xx, y, zz)) return false;
        }
        return true;
    }

    /** Sets a cell if it is open air outside every clear zone and, over a route, high enough to leave the headroom. */
    static boolean put(CaveGen g, int x, int y, int z, String data) {
        CavePlan p = g.plan;
        if (!p.in(x, y, z) || !p.get(x, y, z).equals(Blocks.AIR) || g.inZone(x, y, z) || g.inGateBox(x, y, z)) return false;
        if (x < 1 || z < 1 || x >= CaveGen.W - 1 || z >= CaveGen.D - 1 || y < g.highestFloorNear(x, z, 2) + 8) return false;
        if (p.isProtected(x, y, z)) return false;
        // Nothing of a signature tree reaches into the passage tunnel or chamber two, or the cell beside them.
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int k = g.kind[x + dx][z + dz];
            if (k == 3 || k == 4) return false;
        }
        p.set(x, y, z, data);
        return true;
    }

    // ---------------------------------------------------------------------------------------------------------------

    // Scratch overrides for concept renders (not in the plugin).
    public static String W_BARK = "minecraft:pale_oak_wood[axis=y]", W_LIGHT_A = "minecraft:pearlescent_froglight",
        W_LIGHT_B = "minecraft:verdant_froglight", W_LEAF_A = "minecraft:azalea_leaves[distance=7,persistent=true,waterlogged=false]",
        W_LEAF_B = "minecraft:flowering_azalea_leaves[distance=7,persistent=true,waterlogged=false]", W_TOP_A = "minecraft:moss_block",
        W_TOP_B = "minecraft:pale_moss_block", W_STRAND = "pale_hanging_moss";
    public static double W_BERRY = 0.35;
    public static String M_BARK = "minecraft:crimson_hyphae[axis=y]", M_KNOT = "minecraft:ochre_froglight",
        M_LIGHT = "minecraft:shroomlight", M_LEAF = "minecraft:nether_wart_block", M_TOP = "minecraft:red_mushroom_block";

    static boolean willow(CaveGen g, Random rng) {
        double crownR = 6 + rng.nextDouble() * 4.5, tr = 1.2 + rng.nextDouble() * 0.9;
        Site s = site(g, rng, tr, crownR, 22);
        if (s == null) return false;
        CavePlan p = g.plan;
        int f = s.f(), straight = s.top() + 7;
        int crownBase = Math.max(f + 13, s.top() + 9) + rng.nextInt(4);
        int crownTop = Math.min(g.ceil[s.x()][s.z()] - 2, crownBase + 5 + rng.nextInt(4));
        double leanX = (rng.nextDouble() - 0.5) * 0.35, leanZ = (rng.nextDouble() - 0.5) * 0.35;
        String bark = W_BARK;
        // Trunk: straight to seven over the floors near it, then leaning gently, swelling where it opens into the crown.
        double tx = s.x(), tz = s.z();
        for (int y = f + 1; y <= crownBase + 1; y++) {
            boolean free = y > straight;
            double cxy = s.x() + (free ? leanX * (y - straight) : 0), czy = s.z() + (free ? leanZ * (y - straight) : 0);
            double swell = y > crownBase - 3 ? 1 + 0.35 * (y - crownBase + 3) : 1;
            double rr = tr * swell * (free ? 1 + 0.12 * g.n1.get(cxy / 2.0, y / 3.0, czy / 2.0) : 1);
            for (int x = (int) (cxy - rr - 1); x <= cxy + rr + 1; x++) for (int z = (int) (czy - rr - 1); z <= czy + rr + 1; z++)
                if (Math.hypot(x - cxy, z - czy) <= rr) {
                    if (!free) { if (p.get(x, y, z).equals(Blocks.AIR)) p.set(x, y, z, bark); }
                    else put(g, x, y, z, bark);
                }
            tx = cxy; tz = czy;
        }
        // Branches: a few limbs that reach out and up into the crown.
        int limbs = 4 + rng.nextInt(3);
        for (int i = 0; i < limbs; i++) {
            double a = (i + rng.nextDouble() * 0.6) * Math.PI * 2 / limbs, len = crownR * (0.55 + rng.nextDouble() * 0.3);
            int y0 = crownBase - 1 + rng.nextInt(3);
            for (double t = 0; t <= len; t += 0.5) {
                int x = (int) Math.round(tx + Math.cos(a) * t), z = (int) Math.round(tz + Math.sin(a) * t), y = y0 + (int) Math.round(t * 0.45);
                put(g, x, y, z, bark);
            }
        }
        // Crown: an umbrella of leaves and moss, thicker at the middle, with cool light set inside its underside.
        List<int[]> underside = new ArrayList<>();
        int R = (int) Math.ceil(crownR) + 1;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
            double ang = Math.atan2(dz, dx), d = Math.hypot(dx, dz);
            double edge = crownR * (1 + 0.18 * g.n2.get(Math.cos(ang) * 1.7 + 40, Math.sin(ang) * 1.7 + 40));
            if (d > edge) continue;
            double t = d / edge;
            int x = (int) Math.round(tx) + dx, z = (int) Math.round(tz) + dz;
            int hi = crownBase + (int) Math.round((crownTop - crownBase) * (1 - t * t));
            int thick = 2 + (int) Math.round(2 * (1 - t));
            int lo = hi - thick + 1;
            boolean any = false;
            // Round 7: the crown is laid in layers, never speckled: leaf through its body, the top tone on its upper
            // skin, and light only in one ring under it (a broken band at two thirds out), the way a lamp shade glows.
            double ring = Math.abs(t - 0.62);
            boolean band = ring < 0.07 && g.n3.get(Math.cos(ang) * 2.2 + 9, Math.sin(ang) * 2.2 - 9) > -0.2;
            for (int y = lo; y <= hi; y++) {
                String b = y == lo && band ? (t < 0.62 ? W_LIGHT_A : W_LIGHT_B)
                    : y == hi ? (t < 0.5 ? W_TOP_A : W_TOP_B)
                    : (y == hi - 1 && t > 0.8 ? W_LEAF_B : W_LEAF_A);
                if (put(g, x, y, z, b)) any = true;
            }
            if (any) underside.add(new int[] {x, lo - 1, z, (int) Math.round(t * 100)});
        }
        // Curtains: long at the rim, shorter inside, silver moss with glow berries among it.
        int strands = 0;
        for (int[] u : underside) {
            int x = u[0], y = u[1], z = u[2];
            double t = u[3] / 100.0, h = g.hash(x, y, z, 31);
            if (h > 0.25 + 0.6 * t) continue;
            int ground = g.kind[x][z] != 0 ? g.floor[x][z] : y - 30;
            int room = y - (ground + 4);
            if (room < 1) continue;
            int len = (int) Math.round(room * (0.25 + 0.75 * t) * (0.55 + 0.45 * g.hash(x, y, z, 32)));
            boolean berries = g.hash(x, y, z, 33) < W_BERRY;
            for (int i = 0; i < len; i++) {
                int yy = y - i;
                if (!p.get(x, yy, z).equals(Blocks.AIR) || g.inZone(x, yy, z)) break;
                boolean tip = i == len - 1 || !p.get(x, yy - 1, z).equals(Blocks.AIR);
                p.set(x, yy, z, berries ? CaveDress.strandCell("cave_vines", tip, g.hash(x, yy, z, 34) < 0.55)
                    : CaveDress.strandCell(W_STRAND, tip, false));
                if (tip) break;
            }
            strands++;
            if (strands % 9 == 0) p.breathe.add(new int[] {x, Math.max(ground + 3, y - len / 2), z});
        }
        // Round 7: glow sprites drift in two rings under the crown, inside the curtains and just outside them.
        if (g.garden != null) {
            CaveDress.spriteRing(g, tx + 0.5, crownBase - 3, tz + 0.5, crownR * 0.45, 7);
            CaveDress.spriteRing(g, tx + 0.5, crownBase - 5, tz + 0.5, crownR * 0.95, 10);
        }
        p.facts.put("signature at", s.x() + "," + s.z());
        p.facts.put("signature size", "crown " + Math.round(crownR * 2) + " wide, " + (crownTop - f) + " high, " + strands + " strands");
        p.facts.put("signature center", (int) Math.round(tx) + "," + (crownBase - 4) + "," + (int) Math.round(tz));
        return true;
    }

    // ---------------------------------------------------------------------------------------------------------------

    static boolean maple(CaveGen g, Random rng) {
        double spread = 7 + rng.nextDouble() * 3.5, tr = 1.1 + rng.nextDouble() * 0.8;
        Site s = site(g, rng, tr, spread, 26);
        if (s == null) return false;
        CavePlan p = g.plan;
        int f = s.f(), straight = s.top() + 7;
        int tiers = 3 + rng.nextInt(3);
        int first = Math.max(f + 12, s.top() + 9);
        int gap = 4 + rng.nextInt(2);
        int crown = Math.min(g.ceil[s.x()][s.z()] - 3, first + gap * (tiers - 1) + 3);
        double twist = 0.22 + rng.nextDouble() * 0.15, phase = rng.nextDouble() * Math.PI * 2;
        String bark = M_BARK;
        double[] cxAt = new double[CaveGen.H], czAt = new double[CaveGen.H];
        // Trunk: straight low down, then a slow spiral as it rises.
        for (int y = f + 1; y <= crown; y++) {
            boolean free = y > straight;
            double k = free ? Math.min(1.6, (y - straight) * 0.18) : 0;
            double cxy = s.x() + k * Math.cos(phase + y * twist), czy = s.z() + k * Math.sin(phase + y * twist);
            cxAt[y] = cxy; czAt[y] = czy;
            double rr = tr * (1 - 0.45 * Math.max(0, (y - first) / (double) Math.max(1, crown - first)));
            rr = Math.max(0.7, rr);
            for (int x = (int) (cxy - rr - 1); x <= cxy + rr + 1; x++) for (int z = (int) (czy - rr - 1); z <= czy + rr + 1; z++)
                if (Math.hypot(x - cxy, z - czy) <= rr) {
                    if (!free) { if (p.get(x, y, z).equals(Blocks.AIR)) p.set(x, y, z, bark); }
                    else put(g, x, y, z, bark);
                }
        }
        // Round 8: the glowing knots are gone. Lights set in bark read as random specks from the floor (design review).
        // Tiers of fiery leaf clusters, each a ring of lobes turned a little from the one below, glowing underneath.
        int lobesMade = 0;
        for (int i = 0; i < tiers; i++) {
            int ty = first + i * gap;
            if (ty > crown - 1) break;
            double tierR = spread * (1 - 0.6 * i / (double) Math.max(1, tiers - 1));
            int lobes = 5 + rng.nextInt(3);
            for (int l = 0; l < lobes; l++) {
                double a = phase + i * 0.6 + l * Math.PI * 2 / lobes + rng.nextDouble() * 0.4;
                double dist = tierR * (0.55 + rng.nextDouble() * 0.3), lr = 1.6 + rng.nextDouble() * (1.2 + tierR * 0.12);
                double lx = cxAt[ty] + Math.cos(a) * dist, lz = czAt[ty] + Math.sin(a) * dist, ly = ty + 0.5 + rng.nextDouble();
                // A branch out to the lobe.
                for (double t = 0; t <= dist; t += 0.5) put(g, (int) Math.round(cxAt[ty] + Math.cos(a) * t), ty - 1 + (int) Math.round(t * 0.3), (int) Math.round(czAt[ty] + Math.sin(a) * t), bark);
                for (int x = (int) (lx - lr - 1); x <= lx + lr + 1; x++) for (int z = (int) (lz - lr - 1); z <= lz + lr + 1; z++)
                    for (int y = (int) (ly - lr); y <= ly + lr * 0.6; y++) {
                        double dx = (x - lx) / lr, dz = (z - lz) / lr, dy = (y - ly) / (lr * 0.6);
                        double d = dx * dx + dy * dy + dz * dz + 0.25 * g.n1.get(x / 1.7, y / 1.7, z / 1.7);
                        if (d > 1) continue;
                        // Round 7: leaf through the lobe, the top tone on its upper skin, no scattered lights.
                        String b = y >= ly + lr * 0.25 ? M_TOP : M_LEAF;
                        put(g, x, y, z, b);
                    }
                // One light at the heart of the lobe's underside, so each cluster glows from beneath as one lamp.
                put(g, (int) Math.round(lx), (int) Math.floor(ly - lr * 0.35), (int) Math.round(lz), M_LIGHT);
                if (g.garden != null) CaveDress.spriteRing(g, lx, ly - lr - 0.8, lz, lr * 0.9, 2);
                lobesMade++;
                p.breathe.add(new int[] {(int) Math.round(lx), (int) Math.round(ly - lr - 1), (int) Math.round(lz)});
            }
        }
        p.facts.put("signature at", s.x() + "," + s.z());
        p.facts.put("signature size", tiers + " tiers, " + lobesMade + " leaf clusters, " + Math.round(spread * 2) + " wide, " + (crown - f) + " high");
        p.facts.put("signature center", s.x() + "," + (first + 2) + "," + s.z());
        return true;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Round 8 signatures. Both are new shapes, so neither repeats the shipped willow or maple.

    public static String G_STEM = "minecraft:warped_hyphae[axis=y]", G_BAND = "minecraft:stripped_warped_hyphae[axis=y]",
        G_CAP = "minecraft:warped_wart_block", G_UNDER = "minecraft:warped_wart_block", G_LIGHT = "minecraft:shroomlight",
        G_STRAND = "pale_hanging_moss";
    public static String B_BARK = "minecraft:spruce_wood[axis=y]", B_LEAF = "minecraft:orange_terracotta",
        B_TOP = "minecraft:honeycomb_block", B_ACCENT = null, B_CORE = null, B_LIGHT = "minecraft:ochre_froglight", B_HANG = "hanging_roots";
    public static int B_ACCENT_N = 0;

    /**
     * Light held in a crown, about one per {@code per} crown blocks and three or more apart. Leaves let light through,
     * so there it sits two deep over open air and glows through the underside; an opaque crown would bury it, so there
     * it takes an underside cell with crown above, seen only from below.
     */
    static int crownLights(CaveGen g, List<int[]> cells, String light, int per) {
        CavePlan p = g.plan;
        int want = Math.max(1, Math.round(cells.size() / (float) per));
        List<int[]> cand = new ArrayList<>();
        for (int[] c : cells) {
            String b = p.get(c[0], c[1], c[2]);
            if (b.equals(Blocks.AIR) || b.equals(light)) continue;
            boolean leaf = Blocks.name(b).endsWith("_leaves");
            String below = p.get(c[0], c[1] - 1, c[2]), below2 = p.get(c[0], c[1] - 2, c[2]), above = p.get(c[0], c[1] + 1, c[2]);
            if (leaf ? Blocks.name(below).endsWith("_leaves") && below2.equals(Blocks.AIR)
                     : below.equals(Blocks.AIR) && !above.equals(Blocks.AIR)) cand.add(c);
        }
        cand.sort((a, b) -> Double.compare(g.hash(a[0], a[1], a[2], 71), g.hash(b[0], b[1], b[2], 71)));
        List<int[]> put = new ArrayList<>();
        for (int[] c : cand) {
            if (put.size() >= want) break;
            boolean close = false;
            for (int[] q : put) if (Math.abs(q[0] - c[0]) + Math.abs(q[1] - c[1]) + Math.abs(q[2] - c[2]) < 3) close = true;
            if (close) continue;
            p.set(c[0], c[1], c[2], light);
            put.add(c);
        }
        return put.size();
    }

    /** A dome of cap over (cx, cz): top skin, a rim that droops, and glowing gills in a ring underneath. */
    static int cap(CaveGen g, double cx, int base, double cz, double r, int domeH, List<int[]> rim, List<int[]> cells) {
        int R = (int) Math.ceil(r) + 1, gills = 0;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
            double ang = Math.atan2(dz, dx), d = Math.hypot(dx, dz);
            double edge = r * (1 + 0.12 * g.n2.get(Math.cos(ang) * 1.5 + 70, Math.sin(ang) * 1.5 - 70));
            if (d > edge) continue;
            double t = d / edge;
            int x = (int) Math.round(cx) + dx, z = (int) Math.round(cz) + dz;
            int hi = base + (int) Math.round(domeH * Math.sqrt(Math.max(0, 1 - t * t)));
            int lo = t > 0.82 ? hi - 1 - (t > 0.93 ? 1 : 0) : Math.max(base, hi - 1);
            if (t > 0.82) lo = Math.min(lo, base - (t > 0.93 ? 1 : 0));
            // Gills: a broken ring of light in the underside, between a third and three quarters out, cap over it.
            boolean gill = t > 0.32 && t < 0.72 && g.n3.get(ang * 2.4 + 5, t * 3) > -0.15 && g.hash(x, base, z, 72) < 0.55;
            for (int y = lo; y <= hi; y++) {
                String b = y == lo && gill && hi > lo ? G_LIGHT : y == lo ? G_UNDER : G_CAP;
                if (put(g, x, y, z, b)) { cells.add(new int[] {x, y, z}); if (b.equals(G_LIGHT)) gills++; }
            }
            if (t > 0.82) rim.add(new int[] {x, lo - 1, z});
        }
        return gills;
    }

    /**
     * Greatcap (Wartwood): one giant fungus, its stem flared at the root and bending as it rises, under a broad domed
     * cap whose rim droops, with glowing gills underneath and two smaller shelf caps lower on the stem. Short moss hangs
     * from parts of the rim. It reads as a mushroom cluster against the willow's umbrella and the maple's tiers.
     */
    /**
     * A root-flare cell one block above the floor is only placed where it makes a one-block step: ground under it, and
     * every side either ground at the same height or more of the flare. Otherwise it would leave a two-block drop.
     */
    static boolean flareOk(CavePlan p, int x, int f, int z, double cx, double cz, double rr) {
        if (Blocks.passable(p.get(x, f, z))) return false;
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int nx = x + d[0], nz = z + d[1];
            if (Math.hypot(nx - cx, nz - cz) <= rr) continue;
            if (Blocks.passable(p.get(nx, f, nz))) return false;
        }
        return true;
    }

    static boolean greatcap(CaveGen g, Random rng) {
        double capR = 7 + rng.nextDouble() * 3, tr = 1.6 + rng.nextDouble() * 0.7;
        Site s = site(g, rng, tr + 1, capR, 22);
        // Round 8: a crowded or low cave gets a smaller greatcap rather than none, so every cave has its signature.
        if (s == null) { capR = 6 + rng.nextDouble(); tr = 1.4; s = site(g, rng, tr + 0.5, capR, 18); }
        if (s == null) return false;
        CavePlan p = g.plan;
        int f = s.f(), straight = s.top() + 7;
        int capBase = Math.min(g.ceil[s.x()][s.z()] - 6, Math.max(f + 15, s.top() + 10) + rng.nextInt(4));
        double bend = 0.18 + rng.nextDouble() * 0.12, dir = rng.nextDouble() * Math.PI * 2;
        double tx = s.x(), tz = s.z();
        double[] cxAt = new double[CaveGen.H], czAt = new double[CaveGen.H];
        for (int y = f + 1; y <= capBase; y++) {
            boolean free = y > straight;
            double k = free ? bend * Math.pow(y - straight, 1.15) : 0;
            double cxy = s.x() + Math.cos(dir) * k, czy = s.z() + Math.sin(dir) * k;
            cxAt[y] = cxy; czAt[y] = czy;
            double flare = y == f + 1 ? 1.45 : 1; // round 8: one-block root flare only, so it is a step and never a drop
            double rr = tr * flare * (1 + 0.1 * g.n1.get(cxy / 2.0, y / 3.0, czy / 2.0)) * (y > capBase - 2 ? 1.25 : 1);
            String bark = g.hash(0, y, 0, 73) < 0.18 ? G_BAND : G_STEM;
            for (int x = (int) (cxy - rr - 1); x <= cxy + rr + 1; x++) for (int z = (int) (czy - rr - 1); z <= czy + rr + 1; z++)
                if (Math.hypot(x - cxy, z - czy) <= rr) {
                    if (y == f + 1 && Math.hypot(x - cxy, z - czy) > tr * 0.85 && !flareOk(p, x, f, z, cxy, czy, rr)) continue; // 0.85: the stem's noise can pull the ring above inside tr
                    if (!free) { if (p.get(x, y, z).equals(Blocks.AIR) && !g.inZone(x, y, z)) p.set(x, y, z, bark); }
                    else put(g, x, y, z, bark);
                }
            tx = cxy; tz = czy;
        }
        List<int[]> rim = new ArrayList<>(), cells = new ArrayList<>();
        int domeH = 3 + rng.nextInt(2);
        int gills = cap(g, tx, capBase + 1, tz, capR, domeH, rim, cells);
        // Two shelf caps on short limbs from the stem, on opposite sides and at different heights.
        int shelves = 0;
        for (int i = 0; i < 2; i++) {
            int y0 = capBase - 5 - i * 4 - rng.nextInt(2);
            if (y0 <= straight + 1) continue;
            double a = dir + Math.PI * (0.65 + i * 0.7) + (rng.nextDouble() - 0.5) * 0.5, len = 3 + rng.nextDouble() * 2;
            double ex = cxAt[y0], ez = czAt[y0];
            int ey = y0;
            for (double t = 0.5; t <= len; t += 0.5) {
                ex = cxAt[y0] + Math.cos(a) * t; ez = czAt[y0] + Math.sin(a) * t; ey = y0 + (int) Math.round(t * 0.6);
                put(g, (int) Math.round(ex), ey, (int) Math.round(ez), G_STEM);
            }
            double sr = 2.6 + rng.nextDouble() * 1.2;
            List<int[]> sRim = new ArrayList<>(), sCells = new ArrayList<>();
            gills += cap(g, ex, ey + 1, ez, sr, 1 + rng.nextInt(2), sRim, sCells);
            if (sCells.size() > 8) shelves++;
            cells.addAll(sCells);
        }
        // Moss from parts of the drooping rim, short so the cap's shape stays clear.
        int strands = 0;
        for (int[] u : rim) {
            int x = u[0], y = u[1], z = u[2];
            if (g.hash(x, y, z, 74) > 0.32 || !p.get(x, y + 1, z).equals(G_CAP) && !p.get(x, y + 1, z).equals(G_UNDER)) continue;
            int ground = g.kind[x][z] != 0 ? g.highestFloorNear(x, z, 1) : y - 30;
            int len = Math.min(y - (ground + 4), 2 + (int) (g.hash(x, y, z, 75) * 4));
            for (int i = 0; i < len; i++) {
                int yy = y - i;
                if (!p.get(x, yy, z).equals(Blocks.AIR) || g.inZone(x, yy, z)) break;
                boolean tip = i == len - 1 || !p.get(x, yy - 1, z).equals(Blocks.AIR);
                p.set(x, yy, z, CaveDress.strandCell(G_STRAND, tip, false));
                if (tip) break;
            }
            if (len >= 1) strands++;
        }
        if (g.garden != null) {
            CaveDress.spriteRing(g, tx + 0.5, capBase - 3, tz + 0.5, capR * 0.6, 8);
            CaveDress.spriteRing(g, tx + 0.5, capBase - 6, tz + 0.5, capR * 1.0, 6);
        }
        p.breathe.add(new int[] {(int) Math.round(tx), capBase - 3, (int) Math.round(tz)});
        p.facts.put("signature at", s.x() + "," + s.z());
        p.facts.put("signature size", "cap " + Math.round(capR * 2) + " wide, " + (capBase + domeH - f) + " high, " + shelves + " shelf caps, " + gills + " gill lights, " + strands + " strands");
        p.facts.put("signature center", (int) Math.round(tx) + "," + (capBase - 4) + "," + (int) Math.round(tz));
        return true;
    }

    /**
     * Broadcrown (Amberhive): a thick trunk that splits into three or four leaders, each carrying a flat cloud of crown,
     * so the whole reads as one wide canopy at a single height. Light sits in the crown's underside; a few short roots or
     * strands hang from it. Its outline is wide and level, unlike the maple's narrowing tiers.
     */
    static boolean broadcrown(CaveGen g, Random rng) {
        double spread = 9 + rng.nextDouble() * 3, tr = 1.5 + rng.nextDouble() * 0.6;
        Site s = site(g, rng, tr + 1, spread, 22);
        // Round 8: a crowded or low cave gets a smaller broadcrown rather than none, so every cave has its signature.
        if (s == null) { spread = 7.5 + rng.nextDouble(); tr = 1.4; s = site(g, rng, tr + 0.5, spread, 18); }
        if (s == null) return false;
        CavePlan p = g.plan;
        int f = s.f(), straight = s.top() + 7;
        int split = Math.max(f + 11, straight + 2) + rng.nextInt(2);
        int canopy = Math.min(g.ceil[s.x()][s.z()] - 5, split + 5 + rng.nextInt(2));
        for (int y = f + 1; y <= split; y++) {
            double flare = y == f + 1 ? 1.4 : 1; // round 8: one-block root flare only, so it is a step and never a drop
            double rr = tr * flare * (y > split - 2 ? 1.2 : 1);
            for (int x = (int) (s.x() - rr - 1); x <= s.x() + rr + 1; x++) for (int z = (int) (s.z() - rr - 1); z <= s.z() + rr + 1; z++)
                if (Math.hypot(x - s.x(), z - s.z()) <= rr) {
                    if (y == f + 1 && Math.hypot(x - s.x(), z - s.z()) > tr && !flareOk(p, x, f, z, s.x(), s.z(), rr)) continue;
                    if (y <= straight) { if (p.get(x, y, z).equals(Blocks.AIR) && !g.inZone(x, y, z)) p.set(x, y, z, B_BARK); }
                    else put(g, x, y, z, B_BARK);
                }
        }
        // Leaders: out and up from the split, flattening as they reach the canopy.
        int leaders = 3 + rng.nextInt(2);
        double phase = rng.nextDouble() * Math.PI * 2;
        List<double[]> pads = new ArrayList<>();
        pads.add(new double[] {s.x(), canopy + 1, s.z(), spread * 0.42});
        for (int i = 0; i < leaders; i++) {
            double a = phase + i * Math.PI * 2 / leaders + (rng.nextDouble() - 0.5) * 0.5, len = spread * (0.5 + rng.nextDouble() * 0.2);
            double ex = s.x(), ez = s.z(), ey = split;
            for (double t = 0.5; t <= len; t += 0.5) {
                double u = t / len;
                ex = s.x() + Math.cos(a) * t; ez = s.z() + Math.sin(a) * t; ey = split + (canopy - split) * Math.sin(u * Math.PI / 2);
                int bx = (int) Math.round(ex), by = (int) Math.round(ey), bz = (int) Math.round(ez);
                put(g, bx, by, bz, B_BARK);
                if (t < len * 0.4) put(g, bx, by + 1, bz, B_BARK); // thicker near the trunk
            }
            pads.add(new double[] {ex, ey + 1, ez, 3.4 + rng.nextDouble() * 1.4});
        }
        // Crown clouds: flat ellipsoids, the top tone on their upper skin, a fifth of the outer shell left open.
        List<int[]> cells = new ArrayList<>();
        int accentLeft = B_ACCENT == null ? 0 : B_ACCENT_N;
        for (int i = 0; i < pads.size(); i++) {
            double[] pd = pads.get(i);
            double rx = pd[3], ry = 1.9;
            String body = B_LEAF;
            if (accentLeft > 0 && i > 0 && g.hash(i, (int) pd[1], s.x(), 76) < 0.6) { body = B_ACCENT; accentLeft--; }
            for (int x = (int) (pd[0] - rx - 1); x <= pd[0] + rx + 1; x++) for (int z = (int) (pd[2] - rx - 1); z <= pd[2] + rx + 1; z++)
                for (int y = (int) (pd[1] - ry); y <= pd[1] + ry; y++) {
                    double dx = (x - pd[0]) / rx, dz = (z - pd[2]) / rx, dy = (y - pd[1]) / ry;
                    double v = dx * dx + dz * dz + dy * dy + 0.3 * g.n1.get(x / 2.1, y / 2.1, z / 2.1);
                    if (v > 1) continue;
                    if (v > 0.6 && g.hash(x, y, z, 77) < 0.18) continue;
                    String b = body.equals(B_LEAF) && y >= pd[1] + 1 ? B_TOP : body;
                    String data = Blocks.name(b).endsWith("_leaves") && !b.contains("[") ? b + "[distance=7,persistent=true,waterlogged=false]" : b;
                    if (put(g, x, y, z, data)) cells.add(new int[] {x, y, z});
                }
        }
        // A red crown's hidden heart takes the core block, so only the outer red shows (graphic design review).
        if (B_CORE != null) {
            List<int[]> core = new ArrayList<>();
            for (int[] c : cells) {
                boolean open = false;
                for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}})
                    if (Blocks.seeThrough(p.get(c[0] + d[0], c[1] + d[1], c[2] + d[2]))) open = true;
                if (!open) core.add(c);
            }
            for (int[] c : core) p.set(c[0], c[1], c[2], B_CORE);
        }
        int lights = crownLights(g, cells, B_LIGHT, 50);
        // A few short hanging roots or strands from the underside.
        int strands = 0;
        for (int[] c : cells) {
            int x = c[0], y = c[1] - 1, z = c[2];
            if (!p.get(x, y, z).equals(Blocks.AIR) || g.hash(x, y, z, 78) > 0.08) continue;
            int ground = g.kind[x][z] != 0 ? g.highestFloorNear(x, z, 1) : y - 30;
            int len = Math.min(y - (ground + 4), B_HANG.equals("hanging_roots") ? 1 : 1 + (int) (g.hash(x, y, z, 79) * 3));
            for (int i = 0; i < len; i++) {
                int yy = y - i;
                if (!p.get(x, yy, z).equals(Blocks.AIR) || g.inZone(x, yy, z)) break;
                boolean tip = i == len - 1 || !p.get(x, yy - 1, z).equals(Blocks.AIR);
                p.set(x, yy, z, CaveDress.strandCell(B_HANG, tip, false));
                if (tip) break;
            }
            if (len >= 1) strands++;
        }
        if (g.garden != null) {
            CaveDress.spriteRing(g, s.x() + 0.5, canopy - 3, s.z() + 0.5, spread * 0.55, 8);
            CaveDress.spriteRing(g, s.x() + 0.5, canopy - 5, s.z() + 0.5, spread * 0.95, 6);
        }
        p.breathe.add(new int[] {s.x(), canopy - 3, s.z()});
        p.facts.put("signature at", s.x() + "," + s.z());
        p.facts.put("signature size", leaders + " leaders, crown " + Math.round(spread * 2) + " wide, " + (canopy + 3 - f) + " high, " + lights + " crown lights, " + strands + " strands");
        p.facts.put("signature center", s.x() + "," + (canopy - 3) + "," + s.z());
        return true;
    }
}
