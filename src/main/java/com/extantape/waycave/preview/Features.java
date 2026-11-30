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
            default -> false;
        };
        g.plan.facts.put("signature", done ? kind : "none (no room)");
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
                double score = g.ceil[x][z] - s.f() - height + rng.nextDouble() * 6;
                if (score > bestScore) { bestScore = score; best = s; }
            }
            if (tries > 300 && best != null) break;
        }
        if (best == null) for (int x = 3; x < CaveGen.W - 3; x++) for (int z = 3; z < CaveGen.D - 3; z++) {
            Site s = trySite(g, x, z, tr, spread, height, lx, lz, true, why);
            if (s == null) continue;
            // Prefer height to spare, then the middle of the floor over its edges.
            double score = g.ceil[x][z] - s.f() - height - 6 * g.norm(x, z) + g.hash(x, 0, z, 61) * 2;
            if (score > bestScore) { bestScore = score; best = s; }
        }
        if (best == null) g.plan.facts.put("signature rejects", "kind=" + why[0] + " routes=" + why[1] + " ceiling=" + why[2] + " trunk=" + why[3] + " landmark=" + why[4]);
        return best;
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
            for (int y = lo; y <= hi; y++) {
                double h = g.hash(x, y, z, 30);
                String b = y == lo && h < 0.16 ? (h < 0.05 ? W_LIGHT_A : W_LIGHT_B)
                    : h < 0.5 ? W_LEAF_A
                    : h < 0.58 ? W_LEAF_B
                    : h < 0.8 ? W_TOP_A : W_TOP_B;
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
        // Glowing knots: a few bark cells with one face open become ochre light, set into the trunk.
        for (int y = straight + 1; y <= crown; y++) for (int x = s.x() - 4; x <= s.x() + 4; x++) for (int z = s.z() - 4; z <= s.z() + 4; z++) {
            if (!p.get(x, y, z).equals(bark) || g.hash(x, y, z, 40) > 0.12) continue;
            int open = 0;
            for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}}) if (Blocks.passable(p.get(x + d[0], y + d[1], z + d[2]))) open++;
            if (open == 1) p.set(x, y, z, M_KNOT);
        }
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
                        double h = g.hash(x, y, z, 41);
                        boolean under = y <= ly - lr * 0.35;
                        String b = under && h < 0.55 ? M_LIGHT : h < 0.12 ? M_LIGHT
                            : h < 0.8 ? M_LEAF : M_TOP;
                        put(g, x, y, z, b);
                    }
                lobesMade++;
                p.breathe.add(new int[] {(int) Math.round(lx), (int) Math.round(ly - lr - 1), (int) Math.round(lz)});
            }
        }
        p.facts.put("signature at", s.x() + "," + s.z());
        p.facts.put("signature size", tiers + " tiers, " + lobesMade + " leaf clusters, " + Math.round(spread * 2) + " wide, " + (crown - f) + " high");
        p.facts.put("signature center", s.x() + "," + (first + 2) + "," + s.z());
        return true;
    }
}
