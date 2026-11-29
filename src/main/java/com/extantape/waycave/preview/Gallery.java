package com.extantape.waycave.preview;

import java.util.List;

/**
 * A walkable palette gallery: one hall with a bay per palette, side by side. Each bay shows that palette's rock bands,
 * floor, scattered and rare blocks, a column, its glow, a lipped ledge and a tiny pool, with a sign naming it.
 */
public final class Gallery {
    private Gallery() {}

    static final int BAY = 12, FLOOR = 4;

    public static CavePlan generate(long seed, List<Palette> palettes) {
        int w = BAY * palettes.size() + 10, h = 26, d = 28;
        CavePlan p = new CavePlan(w, h, d, seed, "gallery");
        Noise n = new Noise(seed);
        // Hall along x, bays to the north (+z).
        for (int x = 2; x < w - 2; x++) for (int z = 3; z <= 9; z++) for (int y = FLOOR + 1; y <= FLOOR + 10; y++) p.set(x, y, z, Blocks.AIR);
        for (int i = 0; i < palettes.size(); i++) {
            int x0 = 6 + BAY * i;
            for (int x = x0; x < x0 + BAY - 2; x++) for (int z = 10; z <= 22; z++) {
                int f = z >= 19 ? FLOOR + 3 : FLOOR;
                int c = FLOOR + 14 + (int) Math.round(3 * n.get(x / 4.0, z / 4.0));
                for (int y = f + 1; y <= c; y++) p.set(x, y, z, Blocks.AIR);
            }
        }
        // Rock: every void cell next to open space, in the palette of the bay it belongs to.
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) for (int z = 0; z < d; z++) {
            if (!p.isVoid(x, y, z) || !nearOpen(p, x, y, z, 3)) continue;
            Palette pal = palettes.get(Math.max(0, Math.min(palettes.size() - 1, (x - 5) / BAY)));
            p.set(x, y, z, CaveGen.mc(rock(pal, n, seed, x, y, z)));
        }
        for (int i = 0; i < palettes.size(); i++) {
            Palette pal = palettes.get(i);
            int x0 = 6 + BAY * i;
            // Floor.
            for (int x = x0 - 1; x < x0 + BAY - 1; x++) for (int z = 3; z <= 22; z++) for (int y = 1; y < h - 1; y++)
                if (Blocks.passable(p.get(x, y, z)) && !p.isVoid(x, y - 1, z) && !Blocks.passable(p.get(x, y - 1, z)))
                    p.set(x, y - 1, z, CaveGen.mc(Palette.pick(pal.floor(), 0.5 + 0.49 * n.get(x / 3.0, z / 3.0))));
            // A lip along the ledge's edge, a small column, a two by two pool.
            for (int x = x0; x < x0 + BAY - 2; x++) {
                String side = x == x0 ? "none" : "low", other = x == x0 + BAY - 3 ? "none" : "low";
                p.set(x, FLOOR + 4, 19, CaveGen.mc(pal.lip()) + "[east=" + other + ",north=none,south=none,up=false,waterlogged=false,west=" + side + "]");
            }
            for (int y = FLOOR + 1; y < FLOOR + 14; y++) for (int dx = 0; dx <= 1; dx++) for (int dz = 0; dz <= 1; dz++)
                if (Blocks.passable(p.get(x0 + 1 + dx, y, 16 + dz))) p.set(x0 + 1 + dx, y, 16 + dz, CaveGen.mc(pal.column().get((y / 3) % pal.column().size())));
            for (int x = x0 + 5; x <= x0 + 6; x++) for (int z = 14; z <= 15; z++) {
                p.set(x, FLOOR - 1, z, CaveGen.mc(pal.poolBed()));
                p.set(x, FLOOR, z, pal.poolGlow() != null && x == x0 + 5 && z == 14 ? "minecraft:" + pal.poolGlow() + "[pickles=4,waterlogged=true]" : Blocks.WATER);
            }
            // Glow: hanging things from the bay's ceiling, lichen and embedded light on its walls.
            for (int x = x0; x < x0 + BAY - 2; x++) for (int z = 12; z <= 22; z++) {
                int top = -1;
                for (int y = h - 2; y > FLOOR; y--) if (Blocks.passable(p.get(x, y, z)) && !Blocks.passable(p.get(x, y + 1, z)) && !p.isVoid(x, y + 1, z)) { top = y; break; }
                if (top < 0) continue;
                double r = hash(seed, x, top, z, 1);
                if (!pal.hang().isEmpty() && r < 0.10 + 0.15 * pal.hangCover()) {
                    int len = 2 + (int) (Math.pow(hash(seed, x, top, z, 2), 1.5) * 7);
                    String kind = Palette.pick(pal.hang(), hash(seed, x, top, z, 6));
                    for (int k = 0; k < len; k++) {
                        if (!p.get(x, top - k, z).equals(Blocks.AIR)) break;
                        p.set(x, top - k, z, CaveDress.strandCell(kind, k == len - 1, hash(seed, x, top - k, z, 3) < 0.4));
                    }
                } else if (pal.dripstone() && r < 0.30) {
                    p.set(x, top + 1, z, "minecraft:dripstone_block");
                    p.set(x, top, z, CaveGen.drip(2, 0)); p.set(x, top - 1, z, CaveGen.drip(2, 1));
                }
            }
            for (int y = FLOOR + 4; y < FLOOR + 14; y++) for (int z = 12; z <= 22; z++) for (int x = x0; x < x0 + BAY - 2; x++) {
                if (!Blocks.passable(p.get(x, y, z)) || !p.get(x, y, z).equals(Blocks.AIR)) continue;
                String faces = (solid(p, x, y, z - 1) ? "north=true," : "") + (solid(p, x, y, z + 1) ? "south=true," : "")
                    + (solid(p, x + 1, y, z) ? "east=true," : "") + (solid(p, x - 1, y, z) ? "west=true," : "");
                if (faces.isEmpty()) continue;
                double r = hash(seed, x, y, z, 4);
                String face = faces.substring(0, faces.indexOf('='));
                int[] o = CaveGen.offset(face);
                if (pal.wallGlow() != null && r < 0.12) p.set(x, y, z, "minecraft:" + pal.wallGlow() + "[" + faces + "waterlogged=false]");
                else if (r < 0.05 && !pal.nests().isEmpty() && solid(p, x + o[0], y, z + o[2]) && solid(p, x + 2 * o[0], y, z + 2 * o[2])) {
                    // A light set back in a hollow, as in the cave.
                    p.set(x + o[0], y, z + o[2], Blocks.AIR);
                    p.set(x + 2 * o[0], y, z + 2 * o[2], CaveGen.mc(Palette.pick(pal.nests(), hash(seed, x, y, z, 7))));
                } else if (r < 0.07 && pal.cracks() != null && solid(p, x + o[0], y, z + o[2])) p.set(x + o[0], y, z + o[2], CaveGen.mc(pal.cracks()));
            }
            p.labels.add(new CavePlan.Label(x0 + 4.5, FLOOR + 3.0, 9.5, "<white>" + pal.label() + "\n<gray>palette: " + pal.id()));
            p.clearZones.add(new int[] {x0, FLOOR + 1, 7, x0 + BAY - 3, FLOOR + 6, 11});
        }
        p.spawn = new int[] {3, FLOOR + 1, 6};
        p.spawnYaw = -90;
        p.targets.put("spawn", p.spawn);
        p.facts.put("bays", palettes.size());
        Light.fill(p, p.spawn, (x, y, z) -> p.get(x, y + 2, z).equals(Blocks.AIR) ? new int[] {x, y + 2, z} : null);
        return p;
    }

    static boolean solid(CavePlan p, int x, int y, int z) {
        String s = p.get(x, y, z);
        return !s.equals(CavePlan.VOID) && !Blocks.passable(s) && !s.contains("_wall") && !s.contains("dripstone[") && Blocks.top(s) == 1;
    }

    static boolean nearOpen(CavePlan p, int x, int y, int z, int r) {
        for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++)
            if (p.in(x + dx, y + dy, z + dz) && p.get(x + dx, y + dy, z + dz).equals(Blocks.AIR)) return true;
        return false;
    }

    static String rock(Palette pal, Noise n, long seed, int x, int y, int z) {
        int band = Math.floorMod((int) Math.floor((y + 1.2 * n.get(x / 6.0, z / 6.0)) / 2.5), pal.strata().size());
        double r = hash(seed, x, y, z, 5), acc = 0;
        for (var e : pal.patches().entrySet()) { acc += e.getValue() * 0.5; if (r < acc) return e.getKey(); }
        for (var e : pal.rare().entrySet()) { acc += e.getValue() * 6; if (r < acc) return e.getKey(); }
        return pal.strata().get(band);
    }

    static double hash(long seed, int x, int y, int z, int salt) {
        long h = Noise.mix(seed * 0x9E37L + salt * 0x632BL + x * 0x85157AF5L + y * 0x1F1F1F1FL + z * 0x6A09E667L);
        return (h >>> 11) * 0x1.0p-53;
    }
}
