package com.extantape.waycave.preview;

import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

class SweepProbe {
    @Test @EnabledIfSystemProperty(named = "sweep", matches = ".+")
    void sweep() {
        int n = Integer.getInteger("sweep");
        for (Palette p : CavePreviewTest.palettes(new ArrayList<>()).values()) {
            for (long seed = 0; seed <= n; seed++) {
                long s = seed == n ? 20261129L : seed;
                CavePlan plan;
                try { plan = CaveGen.generate(s, p); } catch (IllegalStateException ex) { System.out.println("FAIL " + p.id() + " " + s + " " + ex.getMessage()); continue; }
                Checks.Result walk = ConceptCensus.gentle(Checks.of(plan), plan.spawn, 1, plan.h - 2);
                Checks.Result jump = Checks.reach(Checks.of(plan), plan.spawn, true, 1, plan.h - 2);
                StringBuilder miss = new StringBuilder();
                for (var t : plan.targets.entrySet()) if (!walk.reaches(t.getValue()[0], t.getValue()[1], t.getValue()[2])) miss.append(t.getKey()).append(';');
                Light vis = Light.visible(plan), all = Light.of(plan);
                double sv = 0; int minAll = 99, minVis = 99, under6 = 0;
                for (Checks.Stand st : walk.reached().values()) {
                    int v = Light.feet(plan, vis, st), a = Light.feet(plan, all, st);
                    sv += v; minVis = Math.min(minVis, v); minAll = Math.min(minAll, a); if (v < 6) under6++;
                }
                if (miss.length() > 0 || jump.drops().size() > 0) System.out.println("DETAIL " + p.id() + " " + s + " " + ConceptCensus.checks(plan));
                if (miss.toString().contains("lookout") && Boolean.getBoolean("map")) { int[] L = plan.targets.get("lookout"); System.out.println("MAP " + plan.facts.get("lookout starts from") + "\n" + ConceptCensus.walkMap(plan, Math.max(0, L[0] - 30), Math.max(0, L[2] - 30), Math.min(plan.w - 1, L[0] + 30), Math.min(plan.d - 1, L[2] + 30))); }
                System.out.printf("SWEEP %s %d miss=[%s] drops=%d visMean=%.2f minVis=%d under6=%.0f%% minAll=%d try=%s%n", p.id(), s, miss,
                    jump.drops().size(), sv / walk.reached().size(), minVis, 100.0 * under6 / walk.reached().size(), minAll, plan.facts.get("layout try"));
            }
        }
    }
}
