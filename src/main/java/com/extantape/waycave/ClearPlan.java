package com.extantape.waycave;

import java.util.ArrayList;
import java.util.List;

/**
 * What /gate clearview would change in a cave that's already built: every hanging thing in a clear zone comes out, and
 * invisible lights go in wherever a walkable block would then be below {@link CaveShape#MIN_LIGHT}. Pure: it reads the
 * cave through {@link Probe}, so it's tested without a server, and a dry run is the same plan with nothing done.
 */
record ClearPlan(List<Spot> remove, List<Spot> lights, List<Spot> dim) {
    /** A cell in the shape's coordinates: x and z as the plan counts them, y above the cave's base level. */
    record Spot(int x, int y, int z) {}

    /** What stands in a cell: something that hangs, plain air, something else light gets through, or a block. */
    enum Cell { HANGING, AIR, THROUGH, BLOCK }

    interface Probe {
        Cell at(int x, int y, int z);

        /** How strongly the block there shines, 0 for not at all. */
        int shines(int x, int y, int z);
    }

    static ClearPlan of(CaveShape shape, ClearZones zones, Probe probe) {
        int height = 0;
        for (int x = shape.minX; x < shape.minX + shape.width; x++) {
            for (int z = shape.minZ; z < shape.minZ + shape.depth; z++) if (shape.open(x, z)) height = Math.max(height, shape.topAt(x, z) + 2);
        }
        LightField field = new LightField(shape.width, Math.max(1, height), shape.depth);
        List<Spot> remove = new ArrayList<>();
        List<int[]> shining = new ArrayList<>();
        java.util.Set<Spot> air = new java.util.HashSet<>();
        for (int x = shape.minX; x < shape.minX + shape.width; x++) {
            for (int z = shape.minZ; z < shape.minZ + shape.depth; z++) {
                if (!shape.open(x, z)) continue;
                boolean zone = zones.contains(x, z);
                for (int y = shape.floorAt(x, z); y <= shape.topAt(x, z); y++) {
                    Cell cell = probe.at(x, y, z);
                    boolean out = zone && cell == Cell.HANGING;
                    if (out) remove.add(new Spot(x, y, z));
                    if (out || cell == Cell.AIR) air.add(new Spot(x, y, z));
                    if (out || cell != Cell.BLOCK) field.clear(x - shape.minX, y, z - shape.minZ);
                    int strength = out ? 0 : probe.shines(x, y, z);
                    if (strength > 0) shining.add(new int[] {x - shape.minX, y, z - shape.minZ, strength});
                }
            }
        }
        for (int[] s : shining) field.shine(s[0], s[1], s[2], s[3]);
        List<Spot> lights = new ArrayList<>(), dim = new ArrayList<>();
        for (int x = shape.minX; x < shape.minX + shape.width; x++) {
            for (int z = shape.minZ; z < shape.minZ + shape.depth; z++) {
                if (!shape.walkable(x, z)) continue;
                int feet = shape.floorAt(x, z), wx = x, wz = z;
                int[] added = field.fill(x - shape.minX, feet, z - shape.minZ, CaveShape.MIN_LIGHT,
                    (fx, fy, fz) -> air.contains(new Spot(wx, fy, wz)));
                if (added != null) lights.add(new Spot(x, added[1], z));
            }
        }
        // Asked once all the lights are in: a later one may reach a spot an earlier pass couldn't help.
        for (int x = shape.minX; x < shape.minX + shape.width; x++) {
            for (int z = shape.minZ; z < shape.minZ + shape.depth; z++) {
                if (shape.walkable(x, z) && field.standing(x - shape.minX, shape.floorAt(x, z), z - shape.minZ) < CaveShape.MIN_LIGHT) {
                    dim.add(new Spot(x, shape.floorAt(x, z), z));
                }
            }
        }
        return new ClearPlan(remove, lights, dim);
    }

    boolean nothingToDo() {
        return remove.isEmpty() && lights.isEmpty();
    }
}
