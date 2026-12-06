package com.extantape.waycave.rebuild;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Every reason a cave rebuild or its undo must not go ahead, from facts gathered beforehand. An empty list is the only
 * yes. Anything not known counts against: a fact left null is a refusal, never a pass.
 */
public final class Preflight {
    private Preflight() {}

    /**
     * The looks that ship in palettes.yml (D358, 0.10.0). Since K975 a rebuild may also use a server's own look from the
     * palettes folder, once it passes the safe-block checks; every look then goes through the same layout, gate-place and
     * after-swap checks.
     */
    public static final Set<String> SHIPPED_LOOKS = Set.of("waywillow", "waymaple", "warpglow", "palebloom", "warpglow-full", "palebloom-full");

    /** Spare disk kept free on top of the backup, so the server can still save its worlds. */
    public static final long DISK_MARGIN = 512L * 1024 * 1024;

    /**
     * What is known before a rebuild. Booleans are boxed so "couldn't tell" (null) is a refusal.
     *
     * @param seed the seed asked for, or null if it wasn't a number
     * @param look the look asked for
     * @param lookProblem why the look can't be used (missing, refused or unreadable), or null when it reads cleanly
     * @param caveReadable cave.yml read cleanly (an unreadable one is never overwritten)
     * @param storeReadable gates.yml read cleanly
     * @param oldCaveBuilt the cave stands as its plan says and passed its walk-through
     * @param seeded a rebuilt cave already stands (undo it first)
     * @param busyWith other work that changes the cave or shares the generator, or null when none
     * @param playersInCave people in the cave's world now
     * @param layoutProblem why no layout for this seed and look passed its checks, or null when one did
     * @param siteProblems why the gates have no places, empty when every gate has one
     * @param boxProblem why the box can't be rebuilt (outside the world, or blocks that aren't the cave's in it), or null
     * @param freeBytes usable space where the backup goes, or null if it couldn't be read
     * @param backupBytes how big the backup will be, or null if not known
     */
    public record Facts(Long seed, String look, String lookProblem, Boolean caveReadable, Boolean storeReadable,
                        Boolean oldCaveBuilt, Boolean seeded, String busyWith, Integer playersInCave, String layoutProblem,
                        List<String> siteProblems, String boxProblem, Long freeBytes, Long backupBytes) {}

    public static List<String> rebuild(Facts f) {
        List<String> out = new ArrayList<>();
        if (f.seed() == null) out.add("The seed isn't a number.");
        if (f.look() == null) out.add("No look was named.");
        else if (f.lookProblem() != null) out.add("The look " + f.look() + " can't be used: " + f.lookProblem());
        if (!Boolean.TRUE.equals(f.caveReadable())) out.add("cave.yml couldn't be read, so the cave isn't touched.");
        if (!Boolean.TRUE.equals(f.storeReadable())) out.add("gates.yml couldn't be read, so no gate is moved.");
        if (!Boolean.FALSE.equals(f.seeded())) out.add(Boolean.TRUE.equals(f.seeded()) ? "The cave has already been rebuilt. Undo that first." : "Couldn't tell whether the cave was already rebuilt.");
        else if (!Boolean.TRUE.equals(f.oldCaveBuilt())) out.add("The current cave isn't fully built or didn't pass its walk-through, so there's nothing safe to back up.");
        if (f.busyWith() != null) out.add("Wait for " + f.busyWith() + " to finish.");
        out.addAll(nobodyInside(f.playersInCave()));
        if (f.layoutProblem() != null) out.add("No layout for this seed passed its checks: " + f.layoutProblem());
        if (f.siteProblems() == null) out.add("The gates' places weren't worked out.");
        else out.addAll(f.siteProblems());
        if (f.boxProblem() != null) out.add(f.boxProblem());
        out.addAll(disk(f.freeBytes(), f.backupBytes()));
        return out;
    }

    /** Before an undo: the backup must be there and whole, nobody inside, nothing else changing the cave. */
    public static List<String> undo(Boolean seeded, String backupProblem, String busyWith, Integer playersInCave) {
        List<String> out = new ArrayList<>();
        if (!Boolean.TRUE.equals(seeded)) out.add(seeded == null ? "Couldn't tell whether the cave was rebuilt." : "The cave hasn't been rebuilt, so there's nothing to undo.");
        if (backupProblem != null) out.add("The backup can't be used, so nothing changed: " + backupProblem);
        if (busyWith != null) out.add("Wait for " + busyWith + " to finish.");
        out.addAll(nobodyInside(playersInCave));
        return out;
    }

    static List<String> nobodyInside(Integer players) {
        if (players == null) return List.of("Couldn't tell who is in the cave.");
        if (players > 0) return List.of(players + (players == 1 ? " person is" : " people are") + " in the cave. Everyone leaves first, so nobody has the ground rebuilt under them.");
        return List.of();
    }

    static List<String> disk(Long free, Long need) {
        if (free == null || need == null || need <= 0) return List.of("Couldn't tell whether there's room on disk for the backup.");
        if (free < need * 2 + DISK_MARGIN) return List.of("Not enough free disk for the backup: " + mb(free) + " free, " + mb(need * 2 + DISK_MARGIN) + " needed.");
        return List.of();
    }

    private static String mb(long bytes) { return (bytes / (1024 * 1024)) + " MB"; }
}
