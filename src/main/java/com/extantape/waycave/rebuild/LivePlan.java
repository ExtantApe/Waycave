package com.extantape.waycave.rebuild;

import com.extantape.waycave.preview.Blocks;
import com.extantape.waycave.preview.CavePlan;
import com.extantape.waycave.preview.Checks;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns a seeded preview plan into one for the live cave. The preview hides its passage with a rockfall only some
 * players are shown, which the live cave has no use for: there, the rockfall is placed as real blocks, so nobody can
 * walk past it, and the walk is checked to prove that. Whether to seal it is the owner's choice (rebuild.passage).
 */
public final class LivePlan {
    private LivePlan() {}

    /**
     * Places the rockfall as real blocks and drops the targets behind it, then checks that a jumping player can't reach
     * any spot on the hidden side from the spawn. Returns the problems; empty means the plan is sealed and safe. The plan
     * is changed in place. A plan with no passage needs nothing and passes.
     */
    public static List<String> seal(CavePlan p) {
        if (p.spawn == null) return List.of("The layout has no spawn, so the passage can't be checked.");
        if (p.protectedFromX < 0) return List.of();
        if (p.rockfall.isEmpty()) return List.of("The layout has a hidden side but no rockfall to close it.");
        // Work out every rock first, then place them, so each one reads the walls as they were (as the preview shows it).
        List<int[]> at = new ArrayList<>();
        List<String> rock = new ArrayList<>();
        for (int[] col : p.rockfall) {
            for (int y = 0; y < p.h; y++) {
                if (!Blocks.passable(p.get(col[0], y, col[1]))) continue;
                String r = p.rockfallAt(col[0], y, col[1]);
                if (r == null) continue;
                at.add(new int[] {col[0], y, col[1]});
                rock.add(r);
            }
        }
        for (int i = 0; i < at.size(); i++) p.set(at.get(i)[0], at.get(i)[1], at.get(i)[2], rock.get(i));
        p.targets.entrySet().removeIf(e -> e.getValue()[0] >= p.protectedFromX);
        return reachesHiddenSide(p);
    }

    /** Whether a jumping walk from the spawn gets anywhere on the hidden side. Empty is good. */
    static List<String> reachesHiddenSide(CavePlan p) {
        Checks.Result walk = Checks.reach(Checks.of(p), p.spawn, true, 1, p.h - 2);
        if (walk.reached().isEmpty()) return List.of("Nobody can stand at the layout's spawn.");
        for (Checks.Stand s : walk.reached().values()) {
            if (s.x() >= p.protectedFromX) {
                return List.of("The hidden passage can still be walked into at " + s.x() + " " + s.fy() + " " + s.z() + ", so this layout isn't used.");
            }
        }
        return List.of();
    }
}
