package com.extantape.waycave;

import java.util.ArrayList;
import java.util.List;

/**
 * The columns of the cave kept free of anything that hangs: round every gate, gate place, chamber sign, the Trails board
 * and the monument, so their names can always be read (redesign, section 3). A zone is whole columns, floor to ceiling.
 * Pure, in whatever x and z coordinates the caller uses.
 */
final class ClearZones {
    /** How far to each side of a gate's middle: half its opening and frame, and three blocks more. */
    static final int GATE_SIDE = 5;
    /** A chamber sign spans four and a half blocks each way, and three more are kept clear. */
    static final int SIGN_SIDE = 8;
    /** How far in front of a gate or sign, and how far behind. */
    static final int FRONT = 6, BEHIND = 3;
    /** Round the monument, so the greeting over it reads from where people arrive; and round the Trails board. */
    static final int MONUMENT_REACH = 10, BOARD_REACH = 7;

    private record Box(int x0, int z0, int x1, int z1) {}
    private record Disc(int x, int z, int radius) {}

    private final List<Box> boxes = new ArrayList<>();
    private final List<Disc> discs = new ArrayList<>();

    /** A gate or sign at (x, z), walked up to from the side {@code facing} (N, S, E or W) points to. */
    ClearZones facing(int x, int z, char facing, int side) {
        int fx = CaveShape.dx(facing), fz = CaveShape.dz(facing);
        int ax = Math.abs(fz), az = Math.abs(fx); // along the gate's plane
        int x0 = x - ax * side - fx * BEHIND, x1 = x + ax * side + fx * FRONT;
        int z0 = z - az * side - fz * BEHIND, z1 = z + az * side + fz * FRONT;
        boxes.add(new Box(Math.min(x0, x1), Math.min(z0, z1), Math.max(x0, x1), Math.max(z0, z1)));
        return this;
    }

    /** All round (x, z), for something read from any side. */
    ClearZones around(int x, int z, int radius) {
        discs.add(new Disc(x, z, radius));
        return this;
    }

    boolean contains(int x, int z) {
        for (Box b : boxes) if (x >= b.x0() && x <= b.x1() && z >= b.z0() && z <= b.z1()) return true;
        for (Disc d : discs) {
            long dx = x - d.x(), dz = z - d.z();
            if (dx * dx + dz * dz <= (long) d.radius() * d.radius()) return true;
        }
        return false;
    }

    /**
     * The zones of a plan, in plan coordinates: every gate place, wide enough for a sign too, since any of them may come
     * to hold one, and the monument and Trails board in the start chamber.
     */
    static ClearZones ofPlan(CaveLayout.Plan plan, double boardDistance) {
        ClearZones z = new ClearZones();
        for (CaveLayout.Socket s : plan.sockets()) z.facing(s.x(), s.z(), s.facing(), SIGN_SIDE);
        CaveLayout.Chamber start = plan.start();
        z.around(start.x(), start.z(), MONUMENT_REACH);
        z.around(start.x(), start.z() + (int) Math.round(boardDistance), BOARD_REACH);
        return z;
    }
}
