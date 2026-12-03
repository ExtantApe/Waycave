package com.extantape.waycave.rebuild;

import com.extantape.waycave.preview.CavePlan;
import com.extantape.waycave.preview.Checks;
import java.util.ArrayList;
import java.util.List;

/**
 * The checks after a rebuild, on the blocks the world really holds. A rebuild only counts once every block is what was
 * planned and every gate still stands on open floor a player can walk to from the spawn. Anything else, and the backup
 * goes back.
 */
public final class SwapCheck {
    private SwapCheck() {}

    /** How many differing blocks are named in a report; the count covers the rest. */
    static final int NAMED = 5;

    /** Compares a box block by block. Empty is good. */
    public static List<String> blocks(int x0, int y0, int z0, int w, int h, int d, Snapshot.Reader expected, Snapshot.Reader actual) {
        List<String> named = new ArrayList<>();
        long wrong = 0;
        for (int y = y0; y < y0 + h; y++) for (int z = z0; z < z0 + d; z++) for (int x = x0; x < x0 + w; x++) {
            String want = expected.get(x, y, z), got = actual.get(x, y, z);
            if (want == null || !want.equals(got)) {
                if (wrong++ < NAMED) named.add(x + " " + y + " " + z + " is " + got + ", not " + want);
            }
        }
        if (wrong == 0) return List.of();
        List<String> out = new ArrayList<>();
        out.add(wrong + " blocks aren't what was planned (" + String.join("; ", named) + (wrong > NAMED ? "; ..." : "") + ")");
        return out;
    }

    /**
     * Walks the built cave (in plan cells) from the spawn: every gate's place still fits, and with every gate's trigger
     * treated as a wall, every target and gate front can still be walked to. Empty is good.
     */
    public static List<String> gates(CavePlan p, Checks.Grid built, List<GateSites.Site> sites, int width, int height) {
        List<String> out = new ArrayList<>();
        Checks.Result walk = Checks.gentle(built, p.spawn, 1, p.h - 2);
        if (walk.reached().isEmpty()) return List.of("Nobody can stand at the new spawn.");
        for (GateSites.Site s : sites) {
            if (GateSites.fits(p, built, walk, s, width, height) == null) out.add(s.id() + "'s gate place isn't open floor a player can walk to.");
        }
        out.addAll(GateSites.cuts(p, built, sites, width, height));
        return out;
    }
}
