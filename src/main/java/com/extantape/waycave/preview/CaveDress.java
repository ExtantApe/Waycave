package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Dresses a carved cave in its palette: growth on floors and ledges, curtains from the ceiling, light set into the rock,
 * and the palette's glowing forms. Runs after the rock, lips, pool, gate and signature feature are in place.
 *
 * Art rules it follows (owner review, 2026-11-29): light sources sit in hollows, cracks and growth, never as bare cubes
 * on a wall; hanging growth comes in uneven curtains with bare stretches, never even columns; detail gathers in clusters
 * with calm rock between; places nobody can reach are the most overgrown. Safety rules it keeps: nothing solid where a
 * player could climb onto it, nothing hanging in a clear zone, hollows in the rock too high or too small to stand in.
 */
final class CaveDress {
    final CaveGen g;
    final CavePlan plan;
    final Palette pal;
    /** Reachable feet cells (jumping included), and per column the highest reachable feet height (or -1). */
    final Checks.Result reach;
    final int[][] topReach;
    final List<int[]> nests = new ArrayList<>(), seams = new ArrayList<>();
    int nestCount, crackCells, brackets, groves, curtains, overgrown, scoops;

    CaveDress(CaveGen g) {
        this.g = g; this.plan = g.plan; this.pal = g.pal;
        reach = Checks.reach(Checks.of(plan), plan.spawn, true, 1, plan.h - 2);
        topReach = new int[plan.w][plan.d];
        for (int[] row : topReach) java.util.Arrays.fill(row, -1);
        for (Checks.Stand s : reach.reached().values()) topReach[s.x()][s.z()] = Math.max(topReach[s.x()][s.z()], s.fy());
    }

    int openFaces(int x, int y, int z) {
        int n = 0;
        for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}})
            if (Blocks.passable(plan.get(x + d[0], y + d[1], z + d[2]))) n++;
        return n;
    }

    /**
     * Where the soft glows push the visible glow past the shared cap, some are let go: berries left unlit first, then
     * the highest glowing cracks closed. So every palette shows about the same amount of glow.
     */
    void trimGlow() {
        double[] fg = Census.facesAndGlow(plan);
        double over = fg[1] - Census.GLOW_CAP * fg[0] / 1000;
        if (over <= 0) return;
        List<int[]> lit = new ArrayList<>();
        for (int y = 1; y < plan.h - 1; y++) for (int z = 1; z < plan.d - 1; z++) for (int x = 1; x < plan.w - 1; x++)
            if (plan.get(x, y, z).contains("berries=true")) lit.add(new int[] {x, y, z});
        java.util.Random rng = new java.util.Random(g.seed);
        java.util.Collections.shuffle(lit, rng);
        int unlit = 0;
        for (int[] c : lit) {
            if (over <= 0) break;
            plan.set(c[0], c[1], c[2], plan.get(c[0], c[1], c[2]).replace("berries=true", "berries=false"));
            over -= 14 / 15.0;
            unlit++;
        }
        // Then the highest wall cracks close, the ones furthest from anyone's eye line.
        List<int[]> sm = new ArrayList<>(seams);
        sm.sort((a, b) -> Integer.compare(b[1], a[1]));
        String rock = CaveGen.mc(pal.strata().get(0));
        int closed = 0;
        for (int[] c : sm) {
            if (over <= 0) break;
            if (!plan.get(c[0], c[1], c[2]).equals(Blocks.AIR)) continue;
            if (g.inGate(c[0], c[1], c[2]) || g.inGate(c[3], c[1], c[4])) continue;
            plan.set(c[0], c[1], c[2], rock);
            plan.set(c[3], c[1], c[4], rock);
            over -= 1;
            closed++;
        }
        plan.facts.put("glow trimmed", unlit + " berries, " + closed + " cracks");
    }

    /** Any light from a hollow or crack that later carving left standing out of the rock goes back to rock. */
    void tidyLights() {
        java.util.Set<String> set = new java.util.HashSet<>(pal.nests().keySet());
        if (pal.cracks() != null) set.add(pal.cracks());
        String rock = CaveGen.mc(pal.strata().get(0));
        for (int y = 1; y < plan.h - 1; y++) for (int z = 1; z < plan.d - 1; z++) for (int x = 1; x < plan.w - 1; x++)
            // The gate's own lights stand out of its frame on purpose, and both gate ends must stay identical.
            if (set.contains(Blocks.name(plan.get(x, y, z))) && !plan.get(x, y, z).contains("[") && openFaces(x, y, z) >= 3 && !featureLight(x, y, z)
                && !g.inGate(x, y, z))
                plan.set(x, y, z, rock);
    }

    /** Lights the signature feature grew itself (knots in its bark) are left alone. */
    boolean featureLight(int x, int y, int z) {
        for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
            String n = Blocks.name(plan.get(x + d[0], y + d[1], z + d[2]));
            if (n.endsWith("_hyphae") || n.endsWith("_wood") || n.endsWith("_stem") || n.endsWith("bamboo_block")) return true;
        }
        return false;
    }

    void run() {
        ceilings();
        walls();
        floors();
        if (g.garden != null) g.garden.posts(this); // scratch (concepts v4)
        if (pal.groveStem() != null) grove();
        trimTallFlares();
        tidyLights();
        trimGlow();
        plan.facts.put("light nests", nestCount);
        plan.facts.put("glowing crack cells", crackCells);
        plan.facts.put("wall brackets", brackets);
        plan.facts.put("glowing groves", groves);
        plan.facts.put("hanging strands", curtains);
        plan.facts.put("overgrown cells", overgrown);
        plan.facts.put("wall scoops", scoops);
        plan.facts.put("crown lights", crownLightCount);
        plan.facts.put("turned crowns", turned);
        plan.facts.put("red crowns", redCount);
    }

    boolean reachable(int x, int y, int z) { return reach.reaches(x, y, z); }

    /** Highest reachable feet height within r columns, or -1. */
    int reachNear(int x, int z, int r) {
        int top = -1;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int xx = x + dx, zz = z + dz;
            if (xx >= 0 && zz >= 0 && xx < plan.w && zz < plan.d) top = Math.max(top, topReach[xx][zz]);
        }
        return top;
    }

    /** Lowest reachable feet height within r columns, or Integer.MAX_VALUE. */
    int reachLow(int x, int z, int r) {
        int low = Integer.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int xx = x + dx, zz = z + dz;
            if (xx < 0 || zz < 0 || xx >= plan.w || zz >= plan.d || topReach[xx][zz] < 0) continue;
            for (int y = 1; y < plan.h - 1; y++) if (reach.reaches(xx, y, zz)) { low = Math.min(low, y); break; }
        }
        return low;
    }

    /** A solid thing whose top a player would stand on at standY is out of reach: well above every reachable spot near it. */
    boolean outOfReach(int x, int z, int standY, int r) {
        int near = reachNear(x, z, r);
        return near < 0 || standY >= near + 3;
    }

    boolean air(int x, int y, int z) { return plan.get(x, y, z).equals(Blocks.AIR); }

    /** Round the rockfall: kept plain, so the heap meets ordinary rock. */
    boolean nearHidden(int x, int z) {
        int b = plan.protectedFromX;
        return b >= 0 && x >= b && x <= b + 3 && Math.abs(z - plan.niche.get(0)[1]) <= 4;
    }

    /** Beside the rockfall: no hollows carved, so nothing opens toward the hidden side. */
    boolean nearCrevice(int x, int z) {
        int b = plan.protectedFromX;
        return b >= 0 && x >= b - 1 && x <= b + 4 && Math.abs(z - plan.niche.get(0)[1]) <= 4;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Ceilings: curtains in uneven clusters, and dripstone where the palette has it

    void ceilings() {
        for (int x = 1; x < plan.w - 1; x++) for (int z = 1; z < plan.d - 1; z++) {
            if (g.kind[x][z] == 0) continue;
            int f = g.floor[x][z];
            for (int y = plan.h - 2; y > f + 1; y--) {
                if (!air(x, y, z) || !g.isRock(x, y + 1, z)) continue;
                if (g.inZone(x, y, z) || nearHidden(x, z)) break;
                hangFrom(x, y, z, f);
                break;
            }
        }
    }

    void hangFrom(int x, int y, int z, int f) {
        int room = y - (f + 6); // dripstone tips stay six over the floor; soft strands, walked through, may come two lower
        double hs = g.hash(x, y, z, 4);
        if (pal.dripstone() && g.n1.get(x / 5.0, z / 5.0) > 0.42 && hs < 0.3 && room >= 1) {
            int len = Math.min(room, 1 + (int) (Math.pow(g.hash(x, y, z, 5), 1.6) * 5));
            plan.set(x, y + 1, z, "minecraft:dripstone_block");
            for (int i = 0; i < len; i++) plan.set(x, y - i, z, CaveGen.drip(len, i));
            return;
        }
        if (pal.hang().isEmpty() || room < 0) return;
        // Curtain density: broad clusters with bare stretches between, broken up at the edges.
        double field = 0.5 + 0.5 * g.n2.get(x / 11.0, z / 11.0) + 0.22 * g.n4.get(x / 3.5, y / 6.0, z / 3.5);
        double dens = CaveGen.smooth(CaveGen.clamp((field - (1 - pal.hangCover())) / 0.3, 0, 1));
        if (hs >= dens * 0.6) return;
        // Longest near the middle of a curtain, shorter toward its edges, and every strand a little different. A sparse
        // look (hang-cover under 0.5) rarely reaches full density, so its strands would all stay two or three long; its
        // length ramp is narrowed in step with its cover, so its few curtains still run from short edges to long middles.
        // At 0.5 and over this is the density ramp itself, so those looks build exactly as before.
        double ramp = 0.3 * Math.min(1, pal.hangCover() / 0.5);
        double fall = CaveGen.smooth(CaveGen.clamp((field - (1 - pal.hangCover())) / ramp, 0, 1));
        double grow = Math.pow(g.hash(x, y, z, 6), 1.7);
        int len = 1 + (int) Math.round((2 + 15 * fall) * (0.15 + 0.85 * grow));
        // A strand longer than the head room allows stops short of it by a seeded 0 to 2, so a curtain under a low ceiling
        // ends in a ragged edge instead of a row of strands all cut to the same height.
        int cap = room + 2;
        if (len > cap) len = cap - (int) (g.hash(x, y, z, 11) * Math.min(3, cap));
        if (len < 1) return;
        String kind = Palette.pick(pal.hang(), CaveGen.clamp(0.5 + 0.5 * g.n3.get(x / 8.0, z / 8.0) + 0.12 * (g.hash(x, y, z, 7) - 0.5), 0, 0.999));
        if (pal.wallMoss() != null && g.paletteRock(plan.get(x, y + 1, z))) plan.set(x, y + 1, z, leafy(pal.wallMoss()));
        strand(x, y, z, len, kind, 0.12);
        curtains++;
    }

    /**
     * How long a strand from a cap's droop or a crown's underside hangs, from a seeded 0..1: mostly one to three, now and
     * then up to seven. Before, these ran 1 to 3 or 1 to 4 evenly, so a sparse look whose only strands came from its trees
     * hung an even fringe; curtains are uneven in every look (art rule, 2026-11-29). About two in three are still two or
     * more long, as before.
     */
    static int droopLength(double h) { return 1 + (int) (Math.pow(h, 1.8) * 7); }

    /** One hanging strand of a kind, downward from (x, y, z), len long. Berries on about the given share of vine cells. */
    void strand(int x, int y, int z, int len, String kind, double berries) {
        if (kind == null) return;
        if (kind.equals("spore_blossom")) len = 1; // scratch (round 5): a blossom hangs alone under rock or growth, never in a chain
        for (int i = 0; i < len; i++) {
            if (!air(x, y - i, z) && !Blocks.hanging(plan.get(x, y - i, z))) return;
            boolean tip = i == len - 1 || !air(x, y - i - 1, z);
            plan.set(x, y - i, z, strandCell(kind, tip, g.hash(x, y - i, z, 8) < berries));
            if (tip) return;
        }
    }

    static String strandCell(String kind, boolean tip, boolean berry) {
        return switch (kind) {
            case "cave_vines" -> tip ? "minecraft:cave_vines[age=25,berries=" + berry + "]" : "minecraft:cave_vines_plant[berries=" + berry + "]";
            case "weeping_vines" -> tip ? "minecraft:weeping_vines[age=25]" : "minecraft:weeping_vines_plant";
            case "pale_hanging_moss" -> "minecraft:pale_hanging_moss[tip=" + tip + "]";
            case "hanging_roots" -> "minecraft:hanging_roots[waterlogged=false]";
            case "spore_blossom" -> "minecraft:spore_blossom";
            default -> "minecraft:" + kind;
        };
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Walls: glowing sheets along cracks, light in hollows, glowing cracks, shelf growths, moss over rims

    void walls() {
        for (int y = 2; y < plan.h - 2; y++) for (int z = 2; z < plan.d - 2; z++) for (int x = 2; x < plan.w - 2; x++) {
            if (g.kind[x][z] == 0 || !air(x, y, z) || g.inZone(x, y, z) || nearHidden(x, z)) continue;
            String faces = g.faces(x, y, z);
            if (faces.isEmpty()) continue;
            int lf = g.floor[x][z];
            int[] o = CaveGen.offset(faces.substring(0, faces.indexOf('=')));
            double hs = g.hash(x, y, z, 10);
            boolean carve = !nearCrevice(x, z);
            // Worn walls: small one-high scoops low down, in clusters, too low and small to stand in.
            if (carve && y <= lf + 3 && g.n4.get(x / 4.0 + 20, y / 2.0, z / 4.0) > 0.28 && hs > 0.3 && scoop(x, y, z, o)) continue;
            // Light set back into the rock, in clusters: a hollow with a light behind and growth in front.
            if (carve && !pal.nests().isEmpty() && y >= lf + 3 && hs < pal.nestDensity() * (Garden.NEST_CLUSTERS ? 3 : 1) * (y < lf + 10 ? 2.5 : 1) * zone(x, z) && nestHere(x, y, z) && nest(x, y, z, o, lf)) continue;
            // Thin cracks with a light deep inside, following a seam through the rock.
            if (carve && pal.cracks() != null && y >= lf + 3 && Math.abs(g.n2.get(x / 7.0, y / 3.2, z / 7.0)) < pal.crackWidth()
                && g.n3.get(x / 18.0, y / 14.0, z / 18.0) > -0.15 && crack(x, y, z, o)) continue;
            // Shelf growths out of the wall, too high to reach, with light under them.
            if (carve && pal.bracketCap() != null && hs > 0.985 && g.n4.get(x / 9.0, y / 9.0, z / 9.0) > 0.1 && bracket(x, y, z, o)) continue;
            // Glowing sheets that follow cracks, so they read as seams of light, broken into stretches.
            if (pal.wallGlow() != null && Math.abs(g.n1.get(x / 5.0, y / 6.5, z / 5.0)) < pal.wallGlowWidth() && g.n3.get(x / 15.0, y / 12.0, z / 15.0) > -0.25)
                plan.set(x, y, z, "minecraft:" + pal.wallGlow() + "[" + faces + "waterlogged=false]");
        }
        // Moss over the tops of rims, bulges and shelves nobody stands on, in broad patches.
        if (pal.wallMoss() != null) for (int x = 1; x < plan.w - 1; x++) for (int z = 1; z < plan.d - 1; z++) for (int y = 1; y < plan.h - 2; y++) {
            if (!g.isRock(x, y, z) || !air(x, y + 1, z) || reachable(x, y + 1, z) || plan.get(x, y, z).contains("froglight")
                || plan.get(x, y, z).contains("sea_lantern") || g.n2.get(x / 7.0, y / 7.0, z / 7.0) < 0.1) continue;
            if (isFloorBlock(plan.get(x, y, z)) || !g.paletteRock(plan.get(x, y, z))) continue;
            plan.set(x, y, z, leafy(pal.wallMoss()));
        }
    }

    /** Round 7: how the light zone scales nests here, 0.35 in a calm stretch to 1.65 in a bright grove (1 with no zones). */
    double zone(int x, int z) {
        if (g.garden == null || Garden.GLOW_ZONES <= 0) return 1;
        return 0.35 + 1.3 * g.garden.glow(x, z);
    }

    boolean isFloorBlock(String b) {
        for (String f : pal.floor().keySet()) if (b.equals(CaveGen.mc(f))) return true;
        return false;
    }

    /** Nests gather: near another nest more likely, never closer than three, and none in the calm stretches. */
    boolean nestHere(int x, int y, int z) {
        // Round 8: clustered, so wall light reads as a few lit pockets in the rock, each three to seven nests, with
        // plain rock between them (accessibility review: glare and a busy wall).
        if (Garden.NEST_CLUSTERS) {
            if (g.n4.get(x / 9.0 + 31, y / 7.0, z / 9.0 - 31) < 0.3) return false;
            int near = 0;
            for (int[] n : nests) {
                int d = Math.abs(n[0] - x) + Math.abs(n[1] - y) + Math.abs(n[2] - z);
                if (d < 2) return false;
                if (d < 7) near++;
            }
            return near < 7;
        }
        if (g.n4.get(x / 16.0, y / 12.0, z / 16.0) < -0.1) return false;
        for (int[] n : nests) if (Math.abs(n[0] - x) + Math.abs(n[1] - y) + Math.abs(n[2] - z) < 3) return false;
        return true;
    }

    /**
     * A hollow in the wall: one or two cells deep and one or two high, a light at the back, and the palette's trim in
     * front (moss hanging over the mouth, roots, a carpet on the sill). Never a cell a player could stand in: a hollow is
     * one high unless its floor is three or more over every reachable spot near it.
     */
    boolean nest(int x, int y, int z, int[] o, int lf) {
        int size = (int) (g.hash(x, y, z, 14) * 3); // 0 small, 1 tall, 2 a cluster of two
        int rx = x + o[0], rz = z + o[2];
        int near = reachNear(x, z, 2);
        boolean tall = size >= 1 && (near < 0 || y >= near + 3);
        int[][] cells = tall ? new int[][] {{0, 0}, {0, 1}} : new int[][] {{0, 0}};
        for (int[] c : cells) {
            int yy = y + c[1];
            if (!g.isRock(rx, yy, rz) || !g.isRock(rx + o[0], yy, rz + o[2]) || plan.isVoid(rx + 2 * o[0], yy, rz + 2 * o[2])) return false;
            if (!g.isRock(rx, yy + 1, rz) && c[1] == cells.length - 1) return false;
            if (!g.isRock(rx, y - 1, rz)) return false;
            if (plan.isProtected(rx, yy, rz) != plan.isProtected(x, y, z)) return false;
            // Round 8: only into the cave's own rock, never a trunk, cap or crown that grew against the wall (no lights in trees).
            if (g.garden != null && (!g.paletteRock(plan.get(rx, yy, rz)) || !g.paletteRock(plan.get(rx + o[0], yy, rz + o[2])))) return false;
        }
        for (int[] c : cells) {
            int yy = y + c[1];
            plan.set(rx, yy, rz, Blocks.AIR);
            String light = Palette.pick(pal.nests(), g.hash(rx, yy, rz, 15));
            plan.set(rx + o[0], yy, rz + o[2], CaveGen.mc(light));
            if (size == 2 && c[1] == 0) {
                // A second, smaller light beside it, half behind the rock lip.
                int sx = rx + o[2], sz = rz + o[0];
                if (g.isRock(sx, yy, sz) && g.isRock(sx + o[0], yy, sz + o[2]) && !plan.isVoid(sx + 2 * o[0], yy, sz + 2 * o[2])
                    && (g.garden == null || (g.paletteRock(plan.get(sx, yy, sz)) && g.paletteRock(plan.get(sx + o[0], yy, sz + o[2])))))
                    plan.set(sx + o[0], yy, sz + o[2], CaveGen.mc(Palette.pick(pal.nests(), g.hash(sx, yy, sz, 16))));
            }
        }
        // Trim: something hangs over the mouth or sits on the sill, so the light is seen through growth.
        if (!pal.nestTrim().isEmpty()) {
            String trim = Palette.pick(pal.nestTrim(), g.hash(x, y, z, 17));
            int top = y + cells.length - 1;
            if (Blocks.hanging(CaveGen.mc(trim))) {
                plan.set(rx, top, rz, strandCell(trim, true, false));
                boolean held = g.isRock(x, top + 1, z);
                if (!held && air(x, top + 1, z) && g.isRock(x, top + 2, z)) { plan.set(x, top + 1, z, strandCell(trim, false, false)); held = true; }
                if (held && air(x, top, z) && !g.inZone(x, top, z)) plan.set(x, top, z, strandCell(trim, true, false));
            } else if (g.isRock(rx, y - 1, rz)) plan.set(rx, y, rz, CaveGen.mc(trim));
        }
        nests.add(new int[] {x, y, z});
        plan.breathe.add(new int[] {x, y, z});
        nestCount++;
        return true;
    }

    /** A one-high scoop one cell into the wall, with rock kept above and below it so it never becomes a step. */
    boolean scoop(int x, int y, int z, int[] o) {
        int rx = x + o[0], rz = z + o[2];
        if (!g.paletteRock(plan.get(rx, y, rz)) || !g.isRock(rx, y + 1, rz) || !g.isRock(rx, y - 1, rz)) return false;
        if (plan.isVoid(rx + o[0], y, rz + o[2]) || plan.isProtected(rx, y, rz) != plan.isProtected(x, y, z)) return false;
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            String side = plan.get(rx + d[0], y, rz + d[1]);
            if (side.equals(CavePlan.VOID)) return false;
        }
        plan.set(rx, y, rz, Blocks.AIR);
        scoops++;
        return true;
    }

    /** One cell of a glowing crack: the rock face opens one cell deep, with the light block behind. */
    boolean crack(int x, int y, int z, int[] o) {
        int rx = x + o[0], rz = z + o[2];
        if (!g.isRock(rx, y, rz) || !g.isRock(rx + o[0], y, rz + o[2]) || plan.isVoid(rx + 2 * o[0], y, rz + 2 * o[2])) return false;
        if (!g.isRock(rx, y - 1, rz) && !plan.get(rx, y - 1, rz).equals(Blocks.AIR)) return false;
        if (plan.isProtected(rx, y, rz) != plan.isProtected(x, y, z)) return false;
        if (g.garden != null && (!g.paletteRock(plan.get(rx, y, rz)) || !g.paletteRock(plan.get(rx + o[0], y, rz + o[2])))) return false; // round 8: not in trees
        // No two-high opening low enough to stand in.
        int near = reachNear(x, z, 2);
        boolean openBelow = air(rx, y - 1, rz), openAbove = air(rx, y + 1, rz);
        if ((openBelow || openAbove) && near >= 0 && y - 1 < near + 3) return false;
        if (openFaces(rx + o[0], y, rz + o[2]) > 0) return false;
        plan.set(rx, y, rz, Blocks.AIR);
        plan.set(rx + o[0], y, rz + o[2], CaveGen.mc(pal.cracks()));
        seams.add(new int[] {rx, y, rz, rx + o[0], rz + o[2]});
        crackCells++;
        return true;
    }

    /** A half-round shelf of cap block growing out of the wall, with light blocks under its middle. */
    boolean bracket(int x, int y, int z, int[] o) {
        int r = 1 + (int) (g.hash(x, y, z, 18) * 2.2);
        if (!outOfReach(x, z, y + 1, r + 4) || y < g.highestFloorNear(x, z, r + 4) + 8) return false;
        List<int[]> cap = new ArrayList<>();
        for (int a = -r; a <= r; a++) for (int b = 0; b <= r; b++) {
            if (a * a + b * b > r * r + 1) continue;
            int cx = x - o[0] * b + o[2] * a, cz = z - o[2] * b + o[0] * a;
            if (!air(cx, y, cz) || g.inZone(cx, y, cz) || g.nearRoute(cx, cz, 0) && y < g.floor[cx][cz] + 7) return false;
            cap.add(new int[] {cx, cz, a * a + b * b});
        }
        for (int[] c : cap) {
            plan.set(c[0], y, c[1], CaveGen.mc(pal.bracketCap()));
            if (c[2] <= (r - 1) * (r - 1) + 1 && air(c[0], y - 1, c[1]) && !g.inZone(c[0], y - 1, c[1])) plan.set(c[0], y - 1, c[1], CaveGen.mc(pal.bracketLight()));
        }
        plan.breathe.add(new int[] {x, y - 2, z});
        brackets++;
        return true;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Floors: carpets and small plants where people walk, dense overgrowth where nobody can

    void floors() {
        for (int x = 1; x < plan.w - 1; x++) for (int z = 1; z < plan.d - 1; z++) for (int y = 1; y < plan.h - 2; y++) {
            if (!air(x, y, z) || !g.isRock(x, y - 1, z) || g.inZoneButPool(x, y, z) || nearHidden(x, z)) continue;
            if (plan.get(x, y - 1, z).contains("froglight") || plan.get(x, y - 1, z).contains("lantern")) continue;
            boolean reachable = reachable(x, y, z);
            // Scratch (concepts v3): the garden plants every reachable floor cell by its own rules.
            if (g.garden != null && (reachable || g.garden.paved[x][z]) && g.garden.plant(this, x, y, z)) continue;
            // Seep pools where the palette has a water glow: one sunk cell of water with the glow in it, off the routes.
            if (pal.poolGlow() != null && !g.nearRoute(x, z, 1) && Math.abs(g.n2.get(x / 5.0 + 9, y / 4.0, z / 5.0 + 9)) < 0.1
                && g.n3.get(x / 14.0 + 3, z / 14.0) > 0 && seep(x, y, z)) continue;
            // Glowing seams in the ground, off the routes, where the palette has cracks: light flush in the floor.
            if (pal.cracks() != null && !g.nearRoute(x, z, 1) && Math.abs(g.n2.get(x / 6.0, y / 4.0, z / 6.0)) < pal.crackWidth() * 0.12
                && g.n3.get(x / 16.0, z / 16.0) > -0.2 && g.paletteRockOrFloor(plan.get(x, y - 1, z))) {
                plan.set(x, y - 1, z, CaveGen.mc(pal.cracks()));
                crackCells++;
                continue;
            }
            double patch = 0.5 + 0.5 * g.n4.get(x / 7.0, y / 5.0, z / 7.0), hs = g.hash(x, y, z, 20), hs2 = g.hash(x, y, z, 21);
            boolean wet = poolSide(x, y, z);
            if (reachable) {
                boolean onRoute = g.nearRoute(x, z, 0);
                if (wet && pal.poolEdge() != null && hs < 0.4 && air(x, y + 1, z)) {
                    String facing = new String[] {"north", "south", "east", "west"}[(int) (hs2 * 4)];
                    plan.set(x, y, z, "minecraft:" + pal.poolEdge() + "[facing=" + facing + ",half=lower,waterlogged=false]");
                    plan.set(x, y + 1, z, "minecraft:" + pal.poolEdge() + "[facing=" + facing + ",half=upper,waterlogged=false]");
                } else if (!pal.plants().isEmpty() && patch > 1 - pal.plantCover() * (onRoute ? 0.6 : 1.6) && hs < (onRoute ? 0.25 : 0.7)) {
                    plan.set(x, y, z, plant(Palette.pick(pal.plants(), CaveGen.clamp(0.5 + 0.5 * g.n3.get(x / 5.0, z / 5.0) + 0.2 * (hs2 - 0.5), 0, 0.999)), x, y, z));
                } else if (!pal.carpet().isEmpty() && 0.5 + 0.5 * g.n2.get(x / 6.0, y / 6.0, z / 6.0) > 1 - pal.carpetCover() && hs2 < 0.92) {
                    plan.set(x, y, z, plant(Palette.pick(pal.carpet(), hs), x, y, z));
                }
            } else {
                // Nobody reaches here: thick growth, the cavern's focus where only the eye goes.
                String pick = pal.overgrowth().isEmpty() ? null : Palette.pick(pal.overgrowth(), CaveGen.clamp(patch * 0.8 + 0.2 * hs2, 0, 0.999));
                boolean solid = pick != null && (pick.equals("azalea") || pick.equals("flowering_azalea"));
                if (pick != null && hs < 0.62 && (!solid || (outOfReach(x, z, y + 1, 3) && air(x, y + 1, z)))) plan.set(x, y, z, plant(pick, x, y, z));
                else if (!pal.carpet().isEmpty() && hs < 0.9) plan.set(x, y, z, plant(Palette.pick(pal.carpet(), hs2), x, y, z));
                else continue;
                overgrown++;
            }
        }
    }

    /** Sinks the floor block under (x, y, z) into a one-deep pool cell with the palette's glow, if water can't run. */
    boolean seep(int x, int y, int z) {
        if (!g.paletteRockOrFloor(plan.get(x, y - 1, z)) || !g.isRock(x, y - 2, z)) return false;
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            String side = plan.get(x + d[0], y - 1, z + d[1]);
            if (!g.isRock(x + d[0], y - 1, z + d[1]) || Blocks.water(side) || side.contains("light")) return false;
            if (!Blocks.passable(plan.get(x + d[0], y, z + d[1])) || Blocks.water(plan.get(x + d[0], y, z + d[1]))) return false; // level ground all round
        }
        plan.set(x, y - 2, z, CaveGen.mc(pal.poolBed()));
        plan.set(x, y - 1, z, "minecraft:" + pal.poolGlow() + "[pickles=" + (2 + (int) (g.hash(x, y, z, 26) * 3)) + ",waterlogged=true]");
        crackCells++;
        return true;
    }

    boolean poolSide(int x, int y, int z) {
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (Blocks.water(plan.get(x + d[0], y - 1, z + d[1]))) return true;
        return false;
    }

    /** Scratch (round 5): a block name as placed, with leaves kept from decaying. */
    static String leafy(String n) {
        return CaveGen.mc(n) + (n.endsWith("_leaves") ? "[distance=7,persistent=true,waterlogged=false]" : "");
    }

    String plant(String kind, int x, int y, int z) {
        return switch (kind) {
            case "pink_petals", "wildflowers" -> "minecraft:" + kind + "[facing=" + new String[] {"north", "south", "east", "west"}[(int) (g.hash(x, y, z, 22) * 4)]
                + ",flower_amount=" + (1 + (int) (g.hash(x, y, z, 23) * 4)) + "]";
            case "leaf_litter" -> "minecraft:leaf_litter[facing=" + new String[] {"north", "south", "east", "west"}[(int) (g.hash(x, y, z, 22) * 4)]
                + ",segment_amount=" + (1 + (int) (g.hash(x, y, z, 23) * 4)) + "]";
            case "pale_moss_carpet" -> "minecraft:pale_moss_carpet";
            default -> "minecraft:" + kind;
        };
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Groves: standing glowing growths in many sizes. Tall ones on open floor, off every route, with their caps well
    // over head height; small ones only on shelves nobody can reach.

    void grove() {
        java.util.Random rng = new java.util.Random(Noise.mix(g.seed * 7 + 5));
        int tall = g.garden != null && Garden.TREES >= 0 ? Garden.TREES : 11 + rng.nextInt(6), made = 0;
        for (int tries = 0; tries < 900 && made < tall; tries++) {
            int x = 3 + rng.nextInt(plan.w - 6), z = 3 + rng.nextInt(plan.d - 6);
            if (g.kind[x][z] != 1 || g.nearRoute(x, z, 3.5) || g.inZone(x, g.floor[x][z] + 1, z)) continue;
            int f = g.floor[x][z], top = g.highestFloorNear(x, z, 7);
            int stem = Math.max(top - f + 7, 7) + (int) (Math.pow(rng.nextDouble(), 1.6) * 8);
            int r = 1 + rng.nextInt(3);
            // Scratch (concepts v4): garden trees vary more, from slim saplings to one or two broad crowns.
            if (g.garden != null) { r = rng.nextDouble() < 0.25 ? 1 : 2 + rng.nextInt(2) + (rng.nextDouble() < 0.2 ? 1 : 0); stem += rng.nextInt(5) - 2; }
            if (g.garden != null && Garden.GROWN_TREES) {
                // Scratch (round 6): grown trees. Height and spread come from the seed; spread sets how far the crown reaches.
                int spread = rng.nextDouble() < 0.3 ? 2 : 3 + rng.nextInt(3);
                int height = Math.max(top - f + 9, 9) + (int) (Math.pow(rng.nextDouble(), 1.4) * 9) + spread;
                if (!clearBox(x, z, 1, f + 1, f + Math.min(height, top - f + 6)) || !clearBox(x, z, spread + 2, top + 7, f + height + 4)) continue;
                // Round 8: where the palette keeps turning crowns for mushrooms, a turning spot grows a giant mushroom.
                if (!Garden.TURN_TREES && g.garden.crown(x, z) == 1 && turned < Garden.TURN_MAX) {
                    int mr = 3 + rng.nextInt(2), ms = Math.max(top - f + 7, 8) + rng.nextInt(3);
                    if (clearBox(x, z, mr + 1, f + 1, f + ms + 3)) { mushroom(x, f, z, ms, mr, rng, true); made++; }
                    continue;
                }
                if (grownTree(x, f, z, height, spread, rng)) made++;
                continue;
            }
            if (!clearBox(x, z, r + 1, f + 1, f + stem + 3)) continue;
            mushroom(x, f, z, stem, r, rng, true);
            made++;
        }
        // Small ones crowd the shelves nobody can reach.
        int small = 0;
        for (int tries = 0; tries < 5000 && small < 70; tries++) {
            int x = 2 + rng.nextInt(plan.w - 4), z = 2 + rng.nextInt(plan.d - 4);
            if (g.kind[x][z] == 0) continue;
            for (int y = plan.h - 3; y > 2; y--) {
                if (!air(x, y, z) || !g.isRock(x, y - 1, z) || reachable(x, y, z) || g.inZone(x, y, z)) continue;
                int stem = 1 + rng.nextInt(3), r = stem >= 3 ? 1 : 0;
                if (outOfReach(x, z, y, r + 3) && clearBox(x, z, r, y, y + stem + 1)) { mushroom(x, y - 1, z, stem, r, rng, false); small++; }
                break;
            }
        }
        groves = made + small;
    }

    boolean clearBox(int x, int z, int r, int y0, int y1) {
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) for (int y = y0; y <= y1; y++) {
            String b = plan.get(x + dx, y, z + dz);
            if (!b.equals(Blocks.AIR) && !Blocks.passable(b)) return false;
            if (g.inZone(x + dx, y, z + dz)) return false;
        }
        return true;
    }

    /** A mushroom on the floor at f: a stem, a domed cap of radius r, light under its rim, a tiny cap for r = 0. */
    void mushroom(int x, int f, int z, int stem, int r, java.util.Random rng, boolean tall) {
        String capName = pal.groveCaps().get(rng.nextInt(pal.groveCaps().size()));
        String capBlock = leafy(capName);
        // Scratch (concepts v4): in the garden a tree's crown follows the warmth where it stands, green, turning or red,
        // its stem is a warm wood, and its roots flare out over the ground.
        int crown = g.garden != null && tall ? g.garden.crown(x, z) : 0;
        String red = g.garden != null ? leafy(Garden.RED_CROWN) : "minecraft:nether_wart_block";
        // Round 7: a crown is worn whole. A turning cap is the turn tone all over (or the cool cap when there is none).
        // Classic caps (Garden.CLASSIC_CAPS) and looks with no garden keep their red rim on a turning cap.
        if (crown == 2 && redCount >= Garden.RED_MAX) crown = 1;
        if (crown == 1 && turned >= Garden.TURN_MAX) crown = 0;
        String stemBlock = g.garden != null ? g.garden.stem(x, z, pal.groveStem()) : CaveGen.mc(pal.groveStem());
        boolean classic = Garden.CLASSIC_CAPS;
        if (crown == 1 && g.garden != null && !classic) {
            if (Garden.TURN_CROWN != null) capBlock = leafy(Garden.TURN_CROWN);
            if (Garden.TURN_STEM != null) stemBlock = CaveGen.mc(Garden.TURN_STEM);
            turned++; crown = 0;
        }
        if (crown == 2 && g.garden != null) { redCount++; if (Garden.RED_STEM != null) stemBlock = CaveGen.mc(Garden.RED_STEM); }
        String warmStrands = g.garden == null ? "weeping_vines" : Garden.WARM_STRANDS.equals("none") ? null : Garden.WARM_STRANDS;
        String strands = crown > 0 && warmStrands != null ? warmStrands : pal.groveStrands();
        java.util.Set<String> caps = new java.util.HashSet<>(java.util.List.of(capBlock, red));
        for (int y = f + 1; y <= f + stem; y++) plan.set(x, y, z, stemBlock);
        if (g.garden != null && tall) for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int fx = x + d[0], fz = z + d[1];
            if (g.hash(fx, f, fz, 84) < 0.6 && g.floor[fx][fz] == f && air(fx, f + 1, fz) && g.isRock(fx, f, fz) && !g.inZone(fx, f + 1, fz)) {
                // A flare is a block a player can climb onto, so it only goes where stepping off it is a step, never a
                // drop: every open neighbor must stand at least as high as this floor (exactly as high for a tall one).
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                for (int[] e : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = fx + e[0], nz = fz + e[1];
                    if (nx == x && nz == z) continue;
                    if (g.kind[nx][nz] == 0) continue;
                    if (Blocks.water(plan.get(nx, g.floor[nx][nz], nz)) || Blocks.water(plan.get(nx, g.floor[nx][nz] + 1, nz))) { low = Integer.MIN_VALUE; break; }
                    low = Math.min(low, g.floor[nx][nz]); high = Math.max(high, g.floor[nx][nz]);
                }
                if (low < f) continue;
                plan.set(fx, f + 1, fz, stemBlock);
                if (g.hash(fx, f, fz, 85) < 0.35 && low == f && high == f && air(fx, f + 2, fz)) plan.set(fx, f + 2, fz, stemBlock);
            }
        }
        int cy = f + stem + 1;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int d2 = dx * dx + dz * dz;
            if (d2 > r * r + 1) continue;
            boolean rimCell = d2 > (r - 1) * (r - 1);
            plan.set(x + dx, cy, z + dz, crown == 2 || (crown == 1 && rimCell && g.hash(x + dx, cy, z + dz, 86) < 0.8) ? red : capBlock);
            if (classic) {
                // Classic: glowing gills under the rim, or, where the look has strands, light held in the rim with cap over it.
                boolean rimLight = tall && d2 >= 1 && (r == 1 || rimCell) && g.hash(x + dx, f, z + dz, 13) < 0.75;
                if (rimLight && pal.groveStrands() == null) plan.set(x + dx, cy - 1, z + dz, CaveGen.mc(pal.groveLight()));
                else if (rimLight && g.hash(x + dx, f, z + dz, 12) < 0.9) {
                    plan.set(x + dx, cy, z + dz, CaveGen.mc(pal.groveLight()));
                    plan.set(x + dx, cy + 1, z + dz, crown == 2 ? red : capBlock);
                }
                continue;
            }
            // Round 8: the light sits in the cap's inner ring, in the cap layer with cap over it, so it shows only from
            // below as glowing gills. None on the top and none in the stem.
            boolean ring = r == 1 ? d2 >= 1 : d2 > (r - 2) * (r - 2) && d2 <= (r - 1) * (r - 1);
            boolean rimLight = tall && ring && g.hash(x + dx, f, z + dz, 13) < 0.5;
            if (rimLight) {
                // Light held inside the crown, seen only from below, with crown over it.
                plan.set(x + dx, cy, z + dz, CaveGen.mc(pal.groveLight()));
                plan.set(x + dx, cy + 1, z + dz, crown == 2 ? red : capBlock);
            }
        }
        String topBlock = crown == 2 ? red : capBlock;
        if (r >= 1) plan.set(x, cy + 1, z, topBlock);
        if (r >= 2) for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) plan.set(x + d[0], cy + 1, z + d[1], topBlock);
        // Classic: strands from the rim where the look has them, a small willow, in lengths that follow the stem. A
        // turning cap mixes the look's own strands with the warm ones.
        if (classic && strands != null && tall) for (int dx = -r - 1; dx <= r + 1; dx++) for (int dz = -r - 1; dz <= r + 1; dz++) {
            int xx = x + dx, zz = z + dz;
            if (!air(xx, cy, zz) || g.inZone(xx, cy, zz)) continue;
            boolean rim = false;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (caps.contains(plan.get(xx + d[0], cy, zz + d[1]))) rim = true;
            if (!rim || g.hash(xx, cy, zz, 24) > 0.7) continue;
            plan.set(xx, cy, zz, crown >= 1 ? red : capBlock);
            int len = Math.min(cy - 1 - (Math.max(f, g.highestFloorNear(xx, zz, 1)) + 4), 2 + (int) (g.hash(xx, cy, zz, 25) * (stem - 3)));
            if (len >= 1) strand(xx, cy - 1, zz, len, crown == 1 && g.hash(xx, cy, zz, 87) < 0.5 ? pal.groveStrands() : strands, 0.5);
        }
        if (classic && !tall && stem >= 2 && pal.groveStrands() == null) plan.set(x, f + stem, z, CaveGen.mc(pal.groveLight())); // lit stem top
        // Round 8: the rim droops one block lower round most of the outer ring, so the cap reads as a dome; strands hang
        // from some of the droop.
        if (!classic && tall && r >= 2) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int d2 = dx * dx + dz * dz, xx = x + dx, zz = z + dz;
            if (d2 > r * r + 1 || d2 <= (r - 1) * (r - 1) || !air(xx, cy - 1, zz) || g.inZone(xx, cy - 1, zz)) continue;
            if (g.hash(xx, cy, zz, 24) > 0.6 || cy - 1 < g.highestFloorNear(xx, zz, 1) + 5) continue;
            plan.set(xx, cy - 1, zz, crown == 2 ? red : capBlock);
            int len = Math.min(cy - 2 - (g.highestFloorNear(xx, zz, 1) + 4), droopLength(g.hash(xx, cy, zz, 25)));
            if (strands != null && len >= 1 && g.hash(xx, cy, zz, 26) < 0.45) strand(xx, cy - 2, zz, len, strands, 0.5);
        }
        if (crown == 2 && Garden.RED_CORE != null) redCore(x - r - 1, cy - 1, z - r - 1, x + r + 1, cy + 1, z + r + 1, red);
        // Round 7: a giant mushroom keeps a ring of glow sprites drifting under its cap.
        if (tall && r >= 2) spriteRing(x + 0.5, cy - 1.6, z + 0.5, r + 0.3, 3 + r, f);
        plan.breathe.add(new int[] {x, cy - 2, z});
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Scratch (round 6): grown trees. A trunk that leans and tapers, roots that flare over the ground, branches that
    // rise and fork, and a crown of ragged overlapping lobes, darker underneath and warmer or paler on top, with light
    // held inside. Below seven over the highest floor near it, a tree is trunk and roots only, so nothing is climbable.

    boolean grownTree(int x, int f, int z, int height, int spread, java.util.Random rng) {
        int crown = g.garden.crown(x, z);
        List<String> caps = pal.groveCaps();
        String capA = leafy(caps.get(0)), capB = leafy(caps.get(caps.size() - 1)), red = leafy(Garden.RED_CROWN);
        // Round 7: each tree wears one crown, whole: cool (its two cap tones, dark under and light on top), turning or red.
        if (crown == 2 && redCount >= Garden.RED_MAX) crown = 1;
        if (crown == 1 && (!Garden.TURN_TREES || turned >= Garden.TURN_MAX)) crown = 0;
        String bark = g.garden.stem(x, z, pal.groveStem());
        if (crown == 1) {
            if (Garden.TURN_CROWN != null) { capA = capB = leafy(Garden.TURN_CROWN); }
            if (Garden.TURN_STEM != null) bark = CaveGen.upright(Garden.TURN_STEM);
            turned++; crown = 0;
        }
        if (crown == 2) { capA = capB = red; redCount++; if (Garden.RED_STEM != null) bark = CaveGen.upright(Garden.RED_STEM); }
        String warmStrands = Garden.WARM_STRANDS.equals("none") ? null : Garden.WARM_STRANDS;
        String strands = crown > 0 && warmStrands != null ? warmStrands : pal.groveStrands();
        int top = g.highestFloorNear(x, z, 7), safe = Math.max(top + 7, f + 7), crownY = f + height;
        boolean thick = spread >= 4;
        if (thick) for (int[] d : new int[][] {{1, 0}, {0, 1}, {1, 1}}) {
            int fx = x + d[0], fz = z + d[1];
            if (g.kind[fx][fz] != 1 || g.floor[fx][fz] > f || g.floor[fx][fz] < f - 1 || g.nearRoute(fx, fz, 3)) thick = false;
        }
        // The trunk: straight to just under the safe height, then leaning away, a little more each block.
        double lean = rng.nextDouble() * Math.PI * 2, leanRate = 0.12 + 0.18 * rng.nextDouble();
        int[] ox = new int[height + 2], oz = new int[height + 2];
        for (int y = f + 1; y <= crownY; y++) {
            double over = Math.max(0, y - (safe - 2));
            int dx = (int) Math.round(Math.cos(lean) * over * leanRate), dz = (int) Math.round(Math.sin(lean) * over * leanRate);
            ox[y - f] = dx; oz[y - f] = dz;
            boolean wide = thick && y < f + height * 0.6;
            for (int a = 0; a <= (wide ? 1 : 0); a++) for (int b = 0; b <= (wide ? 1 : 0); b++) {
                int xx = x + dx + a, zz = z + dz + b;
                if (y > safe - 2 && !treeCellOk(xx, y, zz, 0)) return y > safe + 2; // stop the climb where it meets rock
                if (air(xx, y, zz) || Blocks.passable(plan.get(xx, y, zz))) plan.set(xx, y, zz, bark);
            }
        }
        flares(x, f, z, bark, thick);
        // Branches: evenly spread round the trunk with a jitter, each rising as it reaches out, some forking.
        int count = 2 + spread / 2 + rng.nextInt(2);
        double base = rng.nextDouble() * Math.PI * 2;
        List<double[]> lobes = new ArrayList<>();
        lobes.add(new double[] {x + ox[height], crownY + 1, z + oz[height], Math.max(2, spread * 0.8), 0});
        for (int b = 0; b < count; b++) {
            double ang = base + b * Math.PI * 2 / count + (rng.nextDouble() - 0.5) * 0.8;
            int y0 = Math.max(safe, crownY - 2 - rng.nextInt(Math.max(1, Math.min(5, crownY - safe))));
            double len = spread * (0.8 + 0.5 * rng.nextDouble()), rise = 0.3 + 0.35 * rng.nextDouble();
            double[] end = branch(x + ox[y0 - f], y0, z + oz[y0 - f], ang, len, rise, bark);
            if (end == null) continue;
            lobes.add(new double[] {end[0], end[1] + 1, end[2], Math.max(1.6, spread * (0.55 + 0.25 * rng.nextDouble())), b + 1});
            if (spread >= 3 && rng.nextDouble() < 0.6) {
                double[] mid = {x + ox[y0 - f] + Math.cos(ang) * len * 0.55, y0 + len * 0.55 * rise, z + oz[y0 - f] + Math.sin(ang) * len * 0.55};
                double side = rng.nextDouble() < 0.5 ? -0.7 : 0.7;
                double[] twig = branch(mid[0], (int) Math.round(mid[1]), mid[2], ang + side, len * 0.5, rise + 0.15, bark);
                if (twig != null) lobes.add(new double[] {twig[0], twig[1] + 1, twig[2], Math.max(1.4, spread * 0.45), b + 10});
            }
        }
        List<int[]> crownCells = new ArrayList<>();
        // The crown: each lobe an ellipsoid, flatter underneath, its edge broken by noise. Tone follows height in the
        // lobe and the warmth where the tree stands: dark below, the warm or pale tone on top.
        List<int[]> under = new ArrayList<>();
        for (double[] l : lobes) {
            double rx = l[3], ry = Math.max(1.5, l[3] * 0.6);
            for (int xx = (int) Math.floor(l[0] - rx - 1); xx <= l[0] + rx + 1; xx++)
                for (int zz = (int) Math.floor(l[2] - rx - 1); zz <= l[2] + rx + 1; zz++)
                    for (int y = (int) Math.floor(l[1] - ry - 1); y <= l[1] + ry + 1; y++) {
                        double dy = y - l[1], ey = dy < 0 ? ry * 0.7 : ry;
                        double v = ((xx - l[0]) * (xx - l[0]) + (zz - l[2]) * (zz - l[2])) / (rx * rx) + dy * dy / (ey * ey);
                        v += 0.32 * g.n1.get(xx / 2.2 + 31, y / 2.2, zz / 2.2 - 17);
                        if (v > 1 || !air(xx, y, zz) || !treeCellOk(xx, y, zz, 6)) continue;
                        double t = dy / ry + 0.35 * g.n2.get(xx / 3.0 + 5, y / 3.0, zz / 3.0 + 5);
                        // Round 8: gaps. About a fifth of the outer shell stays open, so the crown reads as clumps of
                        // foliage with branches showing through, not as a solid ball.
                        if (v > 0.55 && g.hash(xx, y, zz, 88) < 0.2) continue;
                        String tone = t > 0.3 ? capB : capA;
                        plan.set(xx, y, zz, tone);
                        crownCells.add(new int[] {xx, y, zz});
                    }
            for (int xx = (int) Math.floor(l[0] - rx); xx <= l[0] + rx; xx++) for (int zz = (int) Math.floor(l[2] - rx); zz <= l[2] + rx; zz++)
                for (int y = (int) Math.floor(l[1] - ry); y <= l[1]; y++)
                    if (leaves(xx, y, zz) && air(xx, y - 1, zz)) { under.add(new int[] {xx, y, zz}); break; }
        }
        crownLights(crownCells, CaveGen.mc(pal.groveLight()));
        if (crown == 2 && Garden.RED_CORE != null) redCoreCells(crownCells, red);
        for (int[] u : under) {
            double h = g.hash(u[0], u[1], u[2], 91);
            int floorNear = g.highestFloorNear(u[0], u[2], 1);
            // Round 7: no light blocks scattered through the underside (they read as random things in the tree).
            if (h < 0.3 && strands != null) {
                int len = Math.min(u[1] - 1 - (floorNear + 4), droopLength(g.hash(u[0], u[1], u[2], 92)));
                if (len >= 1) { strand(u[0], u[1] - 1, u[2], len, strands, 0.5); curtains++; }
            }
        }
        // One warm lantern hangs under a branch on about half the trees, in place of the old lantern posts.
        if (Garden.TREE_LANTERNS && rng.nextDouble() < 0.6) for (int[] u : under) {
            int floorNear = g.highestFloorNear(u[0], u[2], 1);
            if (u[1] - 1 >= floorNear + 5 && air(u[0], u[1] - 1, u[2]) && !g.inZone(u[0], u[1] - 1, u[2]) && g.hash(u[0], u[1], u[2], 93) < 0.2) {
                plan.set(u[0], u[1] - 1, u[2], CaveGen.mc(Garden.LAMPS.get(0)) + "[hanging=true,waterlogged=false]");
                break;
            }
        }
        // Round 7: an elaborate tree (four or more lobes) keeps glow sprites drifting under each outer lobe.
        if (lobes.size() >= 4 && Garden.SPRITES > 0) for (double[] l : lobes.subList(1, lobes.size()))
            spriteRing(l[0] + 0.5, l[1] - Math.max(1.5, l[3] * 0.6) - 0.8, l[2] + 0.5, l[3] * 0.8, 2, f);
        plan.breathe.add(new int[] {x, crownY - 1, z});
        return true;
    }

    int turned, redCount, crownLightCount;

    /**
     * Round 8: light held in a crown, about one for every 60 crown blocks, three or more apart. In leaves (which the game
     * lets light through) it sits two deep over open air, so it glows through the underside; in an opaque crown (wart,
     * terracotta, honeycomb) a buried light would never show, so it takes an underside cell, seen only from below.
     */
    void crownLights(List<int[]> cells, String light) {
        if (cells.isEmpty()) return;
        int want = Math.max(1, (int) Math.round(cells.size() / 60.0));
        List<int[]> cand = new ArrayList<>();
        for (int[] c : cells) {
            String b = plan.get(c[0], c[1], c[2]);
            if (Blocks.name(b).endsWith("_leaves")) {
                if (leaves(c[0], c[1] - 1, c[2]) && air(c[0], c[1] - 2, c[2])) cand.add(c);
            } else if (air(c[0], c[1] - 1, c[2]) && !air(c[0], c[1] + 1, c[2])) cand.add(c);
        }
        cand.sort((a, b) -> Double.compare(g.hash(a[0], a[1], a[2], 89), g.hash(b[0], b[1], b[2], 89)));
        List<int[]> put = new ArrayList<>();
        for (int[] c : cand) {
            if (put.size() >= want) break;
            boolean close = false;
            for (int[] q : put) if (Math.abs(q[0] - c[0]) + Math.abs(q[1] - c[1]) + Math.abs(q[2] - c[2]) < 3) close = true;
            if (close) continue;
            plan.set(c[0], c[1], c[2], light);
            put.add(c);
        }
        crownLightCount += put.size();
    }

    /** Round 8: a red crown's hidden heart takes the core block, its outside the red block. */
    void redCoreCells(List<int[]> cells, String red) {
        String core = leafy(Garden.RED_CORE);
        List<int[]> inner = new ArrayList<>();
        for (int[] c : cells) {
            if (!plan.get(c[0], c[1], c[2]).equals(red)) continue;
            boolean open = false;
            for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}})
                if (Blocks.seeThrough(plan.get(c[0] + d[0], c[1] + d[1], c[2] + d[2]))) open = true;
            if (!open) inner.add(c);
        }
        for (int[] c : inner) plan.set(c[0], c[1], c[2], core);
    }

    void redCore(int x0, int y0, int z0, int x1, int y1, int z1, String red) {
        List<int[]> cells = new ArrayList<>();
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) cells.add(new int[] {x, y, z});
        redCoreCells(cells, red);
    }

    /**
     * Round 7: glow sprites on a ring in the air. How many follows the palette's sprite level and the light zone, so a
     * bright grove has more and a calm stretch fewer. Each point is open air, out of every zone, and at least three
     * blocks over the floor beneath it, so it floats over heads and never sits in a path.
     */
    void spriteRing(double cx, double cy, double cz, double r, int base, int floorY) { spriteRing(g, cx, cy, cz, r, base); }

    static void spriteRing(CaveGen g, double cx, double cy, double cz, double r, int base) {
        CavePlan plan = g.plan;
        if (Garden.SPRITES <= 0 || g.garden == null) return;
        plan.spriteRgb = Garden.SPRITE_RGB;
        int n = (int) Math.round(base * Garden.SPRITES * (0.5 + g.garden.glow(cx, cz)));
        double turn = g.hash((int) cx, (int) cy, (int) cz, 95) * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double a = turn + i * Math.PI * 2 / Math.max(1, n) + (g.hash((int) cx + i, (int) cy, (int) cz, 96) - 0.5) * 0.9;
            double rr = r * (0.55 + 0.5 * g.hash((int) cx, (int) cy + i, (int) cz, 97));
            double px = cx + Math.cos(a) * rr, pz = cz + Math.sin(a) * rr, py = cy + (g.hash((int) cx, i, (int) cz, 98) - 0.5) * 1.4;
            int bx = (int) Math.floor(px), by = (int) Math.floor(py), bz = (int) Math.floor(pz);
            if (bx < 1 || bz < 1 || bx >= plan.w - 1 || bz >= plan.d - 1 || !plan.get(bx, by, bz).equals(Blocks.AIR) || g.inZone(bx, by, bz)) continue;
            if (by < g.highestFloorNear(bx, bz, 1) + 3) continue;
            plan.sprites.add(new double[] {px, py, pz, g.hash(bx, by, bz, 99)});
        }
    }

    /** A branch from (x, y, z): out along ang, rising, as single bark blocks; null if it met rock or went too low. */
    double[] branch(double x, int y, double z, double ang, double len, double rise, String bark) {
        double px = x, py = y, pz = z;
        int lx = Integer.MIN_VALUE, ly = 0, lz = 0;
        for (double s = 0.8; s <= len; s += 0.8) {
            px = x + Math.cos(ang) * s; pz = z + Math.sin(ang) * s; py = y + s * rise;
            int bx = (int) Math.round(px), by = (int) Math.round(py), bz = (int) Math.round(pz);
            if (bx == lx && by == ly && bz == lz) continue;
            if (!treeCellOk(bx, by, bz, 6)) return lx == Integer.MIN_VALUE ? null : new double[] {lx, ly, lz};
            if (!air(bx, by, bz) && !plan.get(bx, by, bz).equals(bark)) return lx == Integer.MIN_VALUE ? null : new double[] {lx, ly, lz};
            plan.set(bx, by, bz, bark);
            lx = bx; ly = by; lz = bz;
        }
        return lx == Integer.MIN_VALUE ? null : new double[] {lx, ly, lz};
    }

    /** True where a tree may put a block: in bounds, out of every clear zone and gate box, off the hidden side, and at
     *  least minOver above the highest floor next to it. */
    boolean treeCellOk(int x, int y, int z, int minOver) {
        if (x < 2 || z < 2 || y < 2 || x >= plan.w - 2 || z >= plan.d - 2 || y >= plan.h - 2) return false;
        if (g.inZone(x, y, z) || g.inGateBox(x, y, z) || plan.isProtected(x, y, z)) return false;
        return minOver <= 0 || y >= g.highestFloorNear(x, z, 1) + minOver;
    }

    boolean leaves(int x, int y, int z) {
        String n = Blocks.name(plan.get(x, y, z));
        return n.endsWith("_leaves") || n.endsWith("wart_block");
    }

    /** Root flares round a trunk, one or two high, only where stepping off them is a step and never a drop. */
    void flares(int x, int f, int z, String stemBlock, boolean thick) {
        java.util.Set<Long> foot = new java.util.HashSet<>();
        for (int a = 0; a <= (thick ? 1 : 0); a++) for (int b = 0; b <= (thick ? 1 : 0); b++) foot.add(CaveGen.key(x + a, z + b));
        java.util.Set<Long> tall = new java.util.HashSet<>();
        for (long k : foot) {
            int tx = (int) (k >> 16), tz = (int) (k & 0xFFFF);
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int fx = tx + d[0], fz = tz + d[1];
                if (foot.contains(CaveGen.key(fx, fz))) continue;
                if (g.hash(fx, f, fz, 84) >= (thick ? 0.8 : 0.6) || g.floor[fx][fz] != f || !air(fx, f + 1, fz) || !g.isRock(fx, f, fz) || g.inZone(fx, f + 1, fz)) continue;
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                for (int[] e : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = fx + e[0], nz = fz + e[1];
                    if (foot.contains(CaveGen.key(nx, nz)) || g.kind[nx][nz] == 0) continue;
                    if (Blocks.water(plan.get(nx, g.floor[nx][nz], nz)) || Blocks.water(plan.get(nx, g.floor[nx][nz] + 1, nz))) { low = Integer.MIN_VALUE; break; }
                    low = Math.min(low, g.floor[nx][nz]); high = Math.max(high, g.floor[nx][nz]);
                }
                if (low < f) continue;
                plan.set(fx, f + 1, fz, stemBlock);
                if (g.hash(fx, f, fz, 85) < (thick ? 0.5 : 0.35) && low == f && high == f && air(fx, f + 2, fz)) {
                    plan.set(fx, f + 2, fz, stemBlock); tall.add(CaveGen.key(fx, fz));
                }
            }
        }
        // A two-high flare beside anything one high is a stair onto it, with a drop on the far side. Trim it to one.
        // Round 8: the check runs again once every tree has grown (trimTallFlares), since a later tree's flare can
        // land beside this one and make the stair after the fact.
        for (long k : tall) {
            int fx = (int) (k >> 16), fz = (int) (k & 0xFFFF);
            tallFlares.add(new int[] {fx, f, fz});
            for (int[] e : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = fx + e[0], nz = fz + e[1];
                if (!air(nx, f + 1, nz) && air(nx, f + 2, nz)) { plan.set(fx, f + 2, fz, Blocks.AIR); break; }
            }
        }
    }

    final List<int[]> tallFlares = new ArrayList<>();

    /** After all trees: any two-high flare now standing beside a one-high block is cut to one high. */
    void trimTallFlares() {
        for (int[] t : tallFlares) {
            int fx = t[0], f = t[1], fz = t[2];
            if (air(fx, f + 2, fz)) continue;
            for (int[] e : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = fx + e[0], nz = fz + e[1];
                if (!air(nx, f + 1, nz) && !Blocks.passable(plan.get(nx, f + 1, nz)) && air(nx, f + 2, nz)) { plan.set(fx, f + 2, fz, Blocks.AIR); break; }
            }
        }
    }

    static double share(Map<String, Double> w, String k) {
        double t = 0;
        for (double v : w.values()) t += v;
        return t == 0 ? 0 : w.getOrDefault(k, 0.0) / t;
    }
}
