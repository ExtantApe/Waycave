package com.extantape.waycave.preview;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Both gate ends hold the same blocks: the cave's gate, after all the dressing, matches the blueprint the meadow end is
 * built from. The first server builds of the round 8 looks had the glow tidying turn the gate's own lights to rock.
 */
class GateEndsMatchTest {
    @AfterEach
    void plain() { PaletteStyle.reset(); }

    @SuppressWarnings("unchecked")
    static Map<String, Object> looks() {
        try (InputStream in = GateEndsMatchTest.class.getResourceAsStream("/palettes-v8-plugin.yml")) {
            return (Map<String, Object>) new Yaml().load(in);
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    @Test
    void theCaveGateMatchesTheMeadowGateInEveryLook() {
        Map<String, Object> root = looks();
        Map<String, Palette> all = Palette.readAll(root, new ArrayList<>());
        for (String id : all.keySet()) for (long seed : new long[] {20261129L, 20348238L}) {
            PaletteStyle.use(root, id, seed);
            CavePlan p = CaveGen.generate(seed, all.get(id));
            GateDesign.Signature sig = GateDesign.OVERRIDE != null ? GateDesign.OVERRIDE : GateDesign.deal(seed, List.of("meadow")).get("meadow");
            Map<String, String> want = new HashMap<>();
            for (GateDesign.Part q : GateDesign.build(sig).parts()) want.put(q.a() + "," + q.v() + "," + q.d(), q.data());
            List<String> diff = new ArrayList<>();
            int[] g = p.gate;
            for (int a = GateDesign.A0; a <= GateDesign.A1; a++) for (int v = GateDesign.V0; v <= GateDesign.V1; v++) for (int d = GateDesign.D0; d <= GateDesign.D1; d++) {
                String c = p.get(g[0] + a, g[1] + v, g[2] + d), o = want.getOrDefault(a + "," + v + "," + d, Blocks.AIR);
                if (!c.equals(o)) diff.add(a + "," + v + "," + d + " " + c + " against " + o);
            }
            assertEquals(List.of(), diff, id + "/" + seed + ": the cave's gate differs from the meadow's");
        }
    }
}
