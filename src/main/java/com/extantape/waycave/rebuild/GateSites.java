package com.extantape.waycave.rebuild;

import com.extantape.waycave.preview.Blocks;
import com.extantape.waycave.preview.CavePlan;
import com.extantape.waycave.preview.Checks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where every gate goes in a seeded cave, worked out on the plan before any block changes. A gate is a picture in the
 * air (display entities) with a trigger as wide and tall as its opening, so a site is a flat stretch of floor with that
 * much open space over it and a row of floor in front a player can walk to from the spawn without jumping.
 *
 * <p>A group's gates sit side by side, the first group's nearest the cave's own gate arch. Nothing is guessed: when a
 * gate has no site, or the gates together would cut off any place a player must reach, the whole answer is a refusal
 * and no gate gets a site.
 */
public final class GateSites {
    private GateSites() {}

    /** A gate that needs a site: its id (the world it leads to, or "wayport") and its world group. */
    public record Want(String id, String group) {}

    /**
     * A site in plan cells. (x, y, z) is the block the middle of the gate's bottom edge stands in, as in gates.yml.
     * facing points from the gate to the side a player walks in from: N is -z, S is +z, E is +x, W is -x.
     */
    public record Site(String id, String group, int x, int y, int z, char facing) {
        public int[] step() { return dir(facing); }
    }

    /** Sites for every gate, or why there are none. Never both. */
    public record Result(List<Site> sites, List<String> refusals) {
        public boolean ok() { return refusals.isEmpty(); }
    }

    /** Open blocks kept between two gates, and between a gate and the spawn. */
    static final int GAP = 2, SPAWN_CLEAR = 6;

    static int[] dir(char f) {
        return switch (f) {
            case 'N' -> new int[] {0, -1};
            case 'S' -> new int[] {0, 1};
            case 'E' -> new int[] {1, 0};
            case 'W' -> new int[] {-1, 0};
            default -> throw new IllegalArgumentException("no facing " + f);
        };
    }

    /** The first and last offset across a gate of this width, matching {@code Gate.trigger}: centred on the block's middle. */
    static int lo(int width) { return (int) Math.floor(0.5 - width / 2.0); }
    static int hi(int width) { return (int) Math.ceil(0.5 + width / 2.0) - 1; }

    /** The blocks a gate's trigger covers, as {x, z} at its floor height. */
    static List<int[]> plane(Site s, int width) {
        int[] d = s.step();
        int px = Math.abs(d[1]), pz = Math.abs(d[0]);
        List<int[]> out = new ArrayList<>();
        for (int a = lo(width); a <= hi(width); a++) out.add(new int[] {s.x + a * px, s.z + a * pz});
        return out;
    }

    /** The row a player stands on to walk into the gate. */
    static List<int[]> front(Site s, int width) {
        int[] d = s.step();
        List<int[]> out = new ArrayList<>();
        for (int[] c : plane(s, width)) out.add(new int[] {c[0] + d[0], c[1] + d[1]});
        return out;
    }

    private record Candidate(Site at, boolean backed, double fromAnchor) {}

    /**
     * Finds a site for every wanted gate. width and height are the biggest gate look in use, so any look fits.
     */
    public static Result find(CavePlan p, List<Want> wants, int width, int height) {
        List<String> refusals = new ArrayList<>();
        if (width < 1 || height < 2) return new Result(List.of(), List.of("A gate look is smaller than a gate can be: " + width + " by " + height + "."));
        if (p.spawn == null) return new Result(List.of(), List.of("The layout has no spawn, so nothing can be checked."));
        Set<String> ids = new HashSet<>();
        for (Want w : wants) if (!ids.add(w.id())) refusals.add("Two gates want the same id: " + w.id() + ".");
        if (!refusals.isEmpty()) return new Result(List.of(), refusals);
        if (wants.isEmpty()) return new Result(List.of(), List.of());

        Checks.Grid g = Checks.of(p);
        Checks.Result walk = Checks.gentle(g, p.spawn, 1, p.h - 2);
        if (walk.reached().isEmpty()) return new Result(List.of(), List.of("Nobody can stand at the layout's spawn."));
        List<Candidate> all = candidates(p, g, walk, width, height);
        List<Site> placed = assign(p, g, all, wants, width, height);
        List<String> missing = new ArrayList<>();
        Set<String> got = new HashSet<>();
        for (Site s : placed) got.add(s.id());
        for (Want w : wants) if (!got.contains(w.id())) missing.add(w.id());
        if (!missing.isEmpty()) {
            return new Result(List.of(), List.of("No safe place in the new cave for " + missing.size() + " of " + wants.size()
                + " gates (" + String.join(", ", missing) + "). " + all.size() + " places were looked at."));
        }
        // Each gate was checked as it went in; check them all together once more before saying yes.
        List<String> cut = cuts(p, g, placed, width, height);
        if (!cut.isEmpty()) return new Result(List.of(), List.of("The gates together would cut off part of the cave: " + String.join("; ", cut)));
        return new Result(placed, List.of());
    }

    private static String key(Site s) { return s.x + " " + s.y + " " + s.z + " " + s.facing; }

    private static List<Candidate> candidates(CavePlan p, Checks.Grid g, Checks.Result walk, int width, int height) {
        int[] anchor = p.gate != null ? p.gate : p.spawn;
        List<Candidate> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Checks.Stand f : walk.reached().values()) {
            if (Math.abs(f.sh() - f.fy()) > 1e-6) continue; // the floor in front is a full block
            for (char facing : new char[] {'N', 'S', 'E', 'W'}) {
                int[] d = dir(facing);
                Site s = new Site("", "", f.x() - d[0], f.fy(), f.z() - d[1], facing);
                if (!seen.add(key(s))) continue;
                Boolean backed = fits(p, g, walk, s, width, height);
                if (backed == null) continue;
                double dx = s.x - anchor[0], dz = s.z - anchor[2];
                out.add(new Candidate(s, backed, Math.sqrt(dx * dx + dz * dz)));
            }
        }
        out.sort(Comparator.comparing((Candidate c) -> !c.backed).thenComparingDouble(Candidate::fromAnchor)
            .thenComparingInt(c -> c.at.x).thenComparingInt(c -> c.at.z).thenComparingInt(c -> c.at.facing));
        return out;
    }

    /**
     * Whether a gate fits here: null when it doesn't, otherwise whether a wall stands right behind it (preferred, as the
     * gates in the old cave's chamber walls did).
     */
    static Boolean fits(CavePlan p, Checks.Grid g, Checks.Result walk, Site s, int width, int height) {
        int[] d = s.step();
        boolean backed = true;
        for (int[] c : plane(s, width)) {
            if (!flatFloor(g, c[0], s.y, c[1])) return null;
            for (int y = s.y; y <= s.y + height; y++) if (!Blocks.passable(g.get(c[0], y, c[1]))) return null;
            if (Math.max(Math.abs(c[0] - p.spawn[0]), Math.abs(c[1] - p.spawn[2])) < SPAWN_CLEAR) return null;
            if (p.protectedFromX >= 0 && c[0] >= p.protectedFromX - GAP) return null;
            if (inArch(p, c[0], c[1])) return null;
            for (int y = s.y; y < s.y + height; y++) if (Blocks.passable(g.get(c[0] - d[0], y, c[1] - d[1]))) backed = false;
        }
        for (int[] c : front(s, width)) {
            if (!walk.reaches(c[0], s.y, c[1])) return null;
            if (!flatFloor(g, c[0], s.y, c[1])) return null;
            if (p.protectedFromX >= 0 && c[0] >= p.protectedFromX - GAP) return null;
        }
        return backed;
    }

    /** A full block to stand on just under y, so the gate's picture sits on the ground. */
    private static boolean flatFloor(Checks.Grid g, int x, int y, int z) {
        String below = g.get(x, y - 1, z);
        return !Blocks.passable(below) && !below.equals(CavePlan.VOID) && Blocks.top(below) >= 1.0 - 1e-6 && Blocks.passable(g.get(x, y, z))
            && !Blocks.water(below) && !Blocks.water(g.get(x, y, z));
    }

    /** The plan's own gate arch and a block round it stay as they are. */
    private static boolean inArch(CavePlan p, int x, int z) {
        return p.gate != null && Math.abs(x - p.gate[0]) <= 4 && Math.abs(z - p.gate[2]) <= 2;
    }

    /**
     * Places the gates one at a time, best place first. A place is only taken if, with it and every gate already placed
     * treated as walls, every target and every gate front can still be walked to; otherwise the next best is tried. A
     * gate is left out (and the whole answer refused) only when no free place passes.
     */
    private static List<Site> assign(CavePlan p, Checks.Grid g, List<Candidate> all, List<Want> wants, int width, int height) {
        Map<String, List<Want>> byGroup = new LinkedHashMap<>();
        for (Want w : wants) byGroup.computeIfAbsent(w.group(), k -> new ArrayList<>()).add(w);
        Set<Long> taken = new HashSet<>();
        // More gates only means more walls, so a place that cut a walk off once always will: it is never tried again.
        Set<String> cutting = new HashSet<>();
        List<Site> placed = new ArrayList<>();
        for (List<Want> group : byGroup.values()) {
            Site first = null;
            for (Want w : group) {
                List<Candidate> order = new ArrayList<>();
                for (Candidate c : all) if (!cutting.contains(key(c.at)) && !clashes(c.at, width, taken)) order.add(c);
                if (first != null) {
                    Site f = first;
                    // all is sorted with backed places first, then nearest the arch; later gates of a group go near its first.
                    order.sort(Comparator.comparingDouble((Candidate c) -> score(c, f)).thenComparingInt(c -> c.at.x)
                        .thenComparingInt(c -> c.at.z).thenComparingInt(c -> c.at.facing));
                }
                for (Candidate c : order) {
                    Site s = new Site(w.id(), w.group(), c.at.x, c.at.y, c.at.z, c.at.facing);
                    List<Site> trial = new ArrayList<>(placed);
                    trial.add(s);
                    if (!cuts(p, g, trial, width, height).isEmpty()) {
                        cutting.add(key(c.at));
                        continue;
                    }
                    placed.add(s);
                    take(s, width, taken);
                    if (first == null) first = s;
                    break;
                }
            }
        }
        return placed;
    }

    private static double score(Candidate c, Site first) {
        double dx = c.at.x - first.x, dz = c.at.z - first.z;
        return Math.sqrt(dx * dx + dz * dz) + (c.backed ? 0 : 6) + (c.at.facing == first.facing ? 0 : 1.5) + Math.abs(c.at.y - first.y);
    }

    private static long col(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    private static boolean clashes(Site s, int width, Set<Long> taken) {
        for (int[] c : plane(s, width)) if (taken.contains(col(c[0], c[1]))) return true;
        for (int[] c : front(s, width)) if (taken.contains(col(c[0], c[1]))) return true;
        return false;
    }

    /** Marks a gate, its front row and a gap round both as taken. */
    private static void take(Site s, int width, Set<Long> taken) {
        List<int[]> cells = new ArrayList<>(plane(s, width));
        cells.addAll(front(s, width));
        for (int[] c : cells) for (int dx = -GAP; dx <= GAP; dx++) for (int dz = -GAP; dz <= GAP; dz++) taken.add(col(c[0] + dx, c[1] + dz));
    }

    /**
     * Treats every gate's trigger as a wall (walking into it takes you away) and walks again from the spawn: every target
     * and every gate's front must still be reachable. Returns what isn't. Empty is good.
     */
    public static List<String> cuts(CavePlan p, Checks.Grid g, List<Site> sites, int width, int height) {
        Set<String> blocked = new LinkedHashSet<>();
        for (Site s : sites) for (int[] c : plane(s, width)) for (int y = s.y; y < s.y + height; y++) blocked.add(c[0] + " " + y + " " + c[1]);
        Checks.Grid walled = (x, y, z) -> blocked.contains(x + " " + y + " " + z) ? "minecraft:stone" : g.get(x, y, z);
        Checks.Result walk = Checks.gentle(walled, p.spawn, 1, p.h - 2);
        List<String> out = new ArrayList<>();
        for (var e : p.targets.entrySet()) {
            int[] t = e.getValue();
            if (!walk.reaches(t[0], t[1], t[2])) out.add(e.getKey() + " can't be walked to past the gates");
        }
        for (Site s : sites) {
            for (int[] c : front(s, width)) {
                if (!walk.reaches(c[0], s.y, c[1])) {
                    out.add("the front of " + s.id() + "'s gate can't be walked to");
                    break;
                }
            }
        }
        return out;
    }
}
