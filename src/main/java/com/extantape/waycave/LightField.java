package com.extantape.waycave;

import java.util.ArrayDeque;

/**
 * A box of cells and the block light in it: light spreads one level less each block, through the cells marked clear.
 * Pure, so the cave's lighting is worked out and tested without a server. It's a model, kept on the cautious side
 * (it never counts light through anything not marked clear); the real server's own light is what's checked afterwards.
 */
final class LightField {
    /** How strongly the invisible light blocks shine. */
    static final int FILL_LEVEL = 13;

    final int width, height, depth;
    private final boolean[] clear;
    private final byte[] level;

    LightField(int width, int height, int depth) {
        this.width = width;
        this.height = height;
        this.depth = depth;
        clear = new boolean[width * height * depth];
        level = new byte[width * height * depth];
    }

    private int at(int x, int y, int z) {
        return (x * depth + z) * height + y;
    }

    private boolean in(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < width && y < height && z < depth;
    }

    void clear(int x, int y, int z) {
        if (in(x, y, z)) clear[at(x, y, z)] = true;
    }

    boolean isClear(int x, int y, int z) {
        return in(x, y, z) && clear[at(x, y, z)];
    }

    int level(int x, int y, int z) {
        return in(x, y, z) ? level[at(x, y, z)] : 0;
    }

    /** A light source in this cell. Spreads at once; adding sources only ever makes things brighter. */
    void shine(int x, int y, int z, int strength) {
        if (!in(x, y, z) || level[at(x, y, z)] >= strength) return;
        level[at(x, y, z)] = (byte) strength;
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[] {x, y, z});
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            int next = level[at(c[0], c[1], c[2])] - 1;
            if (next <= 0) continue;
            for (int[] d : SIDES) {
                int nx = c[0] + d[0], ny = c[1] + d[1], nz = c[2] + d[2];
                if (!isClear(nx, ny, nz) || level[at(nx, ny, nz)] >= next) continue;
                level[at(nx, ny, nz)] = (byte) next;
                queue.add(new int[] {nx, ny, nz});
            }
        }
    }

    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** Where an invisible light block may go: only the caller knows which cells are free air. */
    interface Free {
        boolean at(int x, int y, int z);
    }

    /** The dimmer of a standing player's two blocks, feet at height {@code feet}. */
    int standing(int x, int feet, int z) {
        return Math.min(level(x, feet, z), level(x, feet + 1, z));
    }

    /**
     * Makes the spot a player stands in at least {@code min}, adding one light if it isn't. The light goes just over
     * head height where it can, so one lights its neighbors too. Returns its cell as {x, y, z}, or null when none
     * was needed or no free cell would do it; {@link #standing} tells which.
     */
    int[] fill(int x, int feet, int z, int min, Free free) {
        if (standing(x, feet, z) >= min) return null;
        for (int up : new int[] {2, 3, 1, 0}) {
            int y = feet + up;
            if (!isClear(x, y, z) || !free.at(x, y, z)) continue;
            shine(x, y, z, FILL_LEVEL);
            return new int[] {x, y, z};
        }
        return null;
    }
}
