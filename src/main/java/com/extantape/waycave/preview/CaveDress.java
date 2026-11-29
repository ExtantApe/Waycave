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
            if (set.contains(Blocks.name(plan.get(x, y, z))) && !plan.get(x, y, z).contains("[") && openFaces(x, y, z) >= 3 && !featureLight(x, y, z))
                plan.set(x, y, z, rock);
    }

    /** Lights the signature feature grew itself (knots in its bark) are left alone. */
    boolean featureLight(int x, int y, int z) {
        for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
            String n = Blocks.name(plan.get(x + d[0], y + d[1], z + d[2]));
            if (n.endsWith("_hyphae") || n.endsWith("_wood")) return true;
        }
        return false;
    }

    void run() {
        ceilings();
        walls();
        floors();
        if (pal.groveStem() != null) grove();
        tidyLights();
        trimGlow();
        plan.facts.put("light nests", nestCount);
        plan.facts.put("glowing crack cells", crackCells);
        plan.facts.put("wall brackets", brackets);
        plan.facts.put("glowing groves", groves);
        plan.facts.put("hanging strands", curtains);
        plan.facts.put("overgrown cells", overgrown);
        plan.facts.put("wall scoops", scoops);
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
        // Longest near the middle of a curtain, shorter toward its edges, and every strand a little different.
        double grow = Math.pow(g.hash(x, y, z, 6), 1.7);
        int len = 1 + (int) Math.round((2 + 15 * dens) * (0.15 + 0.85 * grow));
        len = Math.min(len, room + 2);
        if (len < 1) return;
        String kind = Palette.pick(pal.hang(), CaveGen.clamp(0.5 + 0.5 * g.n3.get(x / 8.0, z / 8.0) + 0.12 * (g.hash(x, y, z, 7) - 0.5), 0, 0.999));
        if (pal.wallMoss() != null && g.paletteRock(plan.get(x, y + 1, z))) plan.set(x, y + 1, z, CaveGen.mc(pal.wallMoss()));
        strand(x, y, z, len, kind, 0.12);
        curtains++;
    }

    /** One hanging strand of a kind, downward from (x, y, z), len long. Berries on about the given share of vine cells. */
    void strand(int x, int y, int z, int len, String kind, double berries) {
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
            if (carve && !pal.nests().isEmpty() && y >= lf + 3 && hs < pal.nestDensity() * (y < lf + 10 ? 2.5 : 1) && nestHere(x, y, z) && nest(x, y, z, o, lf)) continue;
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
            plan.set(x, y, z, CaveGen.mc(pal.wallMoss()));
        }
    }

    boolean isFloorBlock(String b) {
        for (String f : pal.floor().keySet()) if (b.equals(CaveGen.mc(f))) return true;
        return false;
    }

    /** Nests gather: near another nest more likely, never closer than three, and none in the calm stretches. */
    boolean nestHere(int x, int y, int z) {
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
        }
        for (int[] c : cells) {
            int yy = y + c[1];
            plan.set(rx, yy, rz, Blocks.AIR);
            String light = Palette.pick(pal.nests(), g.hash(rx, yy, rz, 15));
            plan.set(rx + o[0], yy, rz + o[2], CaveGen.mc(light));
            if (size == 2 && c[1] == 0) {
                // A second, smaller light beside it, half behind the rock lip.
                int sx = rx + o[2], sz = rz + o[0];
                if (g.isRock(sx, yy, sz) && g.isRock(sx + o[0], yy, sz + o[2]) && !plan.isVoid(sx + 2 * o[0], yy, sz + 2 * o[2]))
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

    String plant(String kind, int x, int y, int z) {
        return switch (kind) {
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
        int tall = 11 + rng.nextInt(6), made = 0;
        for (int tries = 0; tries < 900 && made < tall; tries++) {
            int x = 3 + rng.nextInt(plan.w - 6), z = 3 + rng.nextInt(plan.d - 6);
            if (g.kind[x][z] != 1 || g.nearRoute(x, z, 3.5) || g.inZone(x, g.floor[x][z] + 1, z)) continue;
            int f = g.floor[x][z], top = g.highestFloorNear(x, z, 7);
            int stem = Math.max(top - f + 7, 7) + (int) (Math.pow(rng.nextDouble(), 1.6) * 8);
            int r = 1 + rng.nextInt(3);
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
        String capBlock = CaveGen.mc(capName) + (capName.endsWith("_leaves") ? "[distance=7,persistent=true,waterlogged=false]" : "");
        for (int y = f + 1; y <= f + stem; y++) plan.set(x, y, z, CaveGen.mc(pal.groveStem()));
        int cy = f + stem + 1;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int d2 = dx * dx + dz * dz;
            if (d2 > r * r + 1) continue;
            plan.set(x + dx, cy, z + dz, capBlock);
            boolean rimLight = tall && d2 >= 1 && (r == 1 || d2 > (r - 1) * (r - 1)) && g.hash(x + dx, f, z + dz, 13) < 0.75;
            if (rimLight && pal.groveStrands() == null) plan.set(x + dx, cy - 1, z + dz, CaveGen.mc(pal.groveLight())); // glowing gills
            else if (rimLight && g.hash(x + dx, f, z + dz, 12) < 0.9) {
                // Light held inside the crown, seen only from below, with crown over it.
                plan.set(x + dx, cy, z + dz, CaveGen.mc(pal.groveLight()));
                plan.set(x + dx, cy + 1, z + dz, capBlock);
            }
        }
        if (r >= 1) plan.set(x, cy + 1, z, capBlock);
        if (r >= 2) for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) plan.set(x + d[0], cy + 1, z + d[1], capBlock);
        // Strands from the rim where the palette has them: a small willow, not a mushroom.
        if (pal.groveStrands() != null && tall) for (int dx = -r - 1; dx <= r + 1; dx++) for (int dz = -r - 1; dz <= r + 1; dz++) {
            int xx = x + dx, zz = z + dz;
            if (!air(xx, cy, zz)) continue;
            boolean rim = false;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (plan.get(xx + d[0], cy, zz + d[1]).equals(capBlock)) rim = true;
            if (!rim || g.hash(xx, cy, zz, 24) > 0.7) continue;
            plan.set(xx, cy, zz, capBlock); // the rim droops one lower
            int len = Math.min(cy - 1 - (f + 4), 2 + (int) (g.hash(xx, cy, zz, 25) * (stem - 3)));
            if (len >= 1) strand(xx, cy - 1, zz, len, pal.groveStrands(), 0.5);
        }
        if (!tall && stem >= 2 && pal.groveStrands() == null) plan.set(x, f + stem, z, CaveGen.mc(pal.groveLight())); // glowing inside the stem's top
        plan.breathe.add(new int[] {x, cy - 2, z});
    }

    static double share(Map<String, Double> w, String k) {
        double t = 0;
        for (double v : w.values()) t += v;
        return t == 0 ? 0 : w.getOrDefault(k, 0.0) / t;
    }
}
