package com.extantape.waycave.preview.tools;

import com.extantape.waycave.preview.Blocks;
import com.extantape.waycave.preview.CaveGen;
import com.extantape.waycave.preview.Checks;
import com.extantape.waycave.preview.CavePlan;
import com.extantape.waycave.preview.Census;
import com.extantape.waycave.preview.ConceptCensus;
import com.extantape.waycave.preview.Features;
import com.extantape.waycave.preview.Garden;
import com.extantape.waycave.preview.Palette;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Scratch: renders the shared-palette concepts with PlanRender's cameras and textures, counts their colors, checks
 * contrast under three kinds of color blindness, and builds the A to D sheet.
 *   ConceptRender <concepts.yml> <palettes.yml> <texdir> <out> [seed]
 */
public final class ConceptRender {
    static final String[] DEF = {Features.W_BARK, Features.W_LIGHT_A, Features.W_LIGHT_B, Features.W_LEAF_A, Features.W_LEAF_B,
        Features.W_TOP_A, Features.W_TOP_B, Features.W_STRAND, Features.M_BARK, Features.M_KNOT, Features.M_LIGHT, Features.M_LEAF, Features.M_TOP};
    static final double DEF_BERRY = Features.W_BERRY;

    static void reset() {
        Features.W_BARK = DEF[0]; Features.W_LIGHT_A = DEF[1]; Features.W_LIGHT_B = DEF[2]; Features.W_LEAF_A = DEF[3];
        Features.W_LEAF_B = DEF[4]; Features.W_TOP_A = DEF[5]; Features.W_TOP_B = DEF[6]; Features.W_STRAND = DEF[7];
        Features.M_BARK = DEF[8]; Features.M_KNOT = DEF[9]; Features.M_LIGHT = DEF[10]; Features.M_LEAF = DEF[11]; Features.M_TOP = DEF[12];
        Features.W_BERRY = DEF_BERRY;
        Garden.reset();
        com.extantape.waycave.preview.GateDesign.OVERRIDE = null;
    }

    static void apply(Map<?, ?> sig) {
        if (sig == null) return;
        for (var e : sig.entrySet()) {
            String k = String.valueOf(e.getKey()), v = String.valueOf(e.getValue());
            switch (k) {
                case "bark" -> { Features.W_BARK = v; Features.M_BARK = v; }
                case "lightA" -> Features.W_LIGHT_A = v;
                case "lightB" -> Features.W_LIGHT_B = v;
                case "leafA" -> Features.W_LEAF_A = v;
                case "leafB" -> Features.W_LEAF_B = v;
                case "topA" -> Features.W_TOP_A = v;
                case "topB" -> Features.W_TOP_B = v;
                case "strand" -> Features.W_STRAND = v;
                case "berry" -> Features.W_BERRY = Double.parseDouble(v);
                case "mbark" -> Features.M_BARK = v;
                case "knot" -> Features.M_KNOT = v;
                case "light" -> Features.M_LIGHT = v;
                case "leaf" -> Features.M_LEAF = v;
                case "top" -> Features.M_TOP = v;
                default -> throw new IllegalArgumentException("sig key " + k);
            }
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> yaml(String path) throws Exception {
        try (var in = new FileInputStream(path)) { return new org.yaml.snakeyaml.Yaml().load(in); }
    }

    static BufferedImage copy(BufferedImage s) {
        BufferedImage c = new BufferedImage(s.getWidth(), s.getHeight(), BufferedImage.TYPE_INT_RGB);
        c.getGraphics().drawImage(s, 0, 0, null);
        return c;
    }

    public static void main(String[] a) throws Exception {
        Map<String, Object> croot = yaml(a[0]);
        List<String> problems = new ArrayList<>();
        Map<String, Palette> concepts = Palette.readAll(croot, problems);
        Map<String, Palette> base = Palette.readAll(yaml(a[1]), problems);
        if (!problems.isEmpty()) throw new IllegalStateException(problems.toString());
        Map<String, Object> raw = (Map<String, Object>) croot.get("palettes");
        Map<String, Object> gateSpec = (Map<String, Object>) croot.getOrDefault("gates", Map.of());
        Map<String, List<BufferedImage>> gateShots = new LinkedHashMap<>();
        Map<String, List<String>> gateNames = new LinkedHashMap<>();
        PlanRender r = new PlanRender(new File(a[2]));
        RENDER = r;
        File out = new File(a[3]);
        out.mkdirs();
        if ("swatch".equals(System.getProperty("mode"))) { swatch(r, out); return; }
        long seed = a.length > 4 ? Long.parseLong(a[4]) : Long.parseLong(System.getProperty("seed", "20261129"));
        String mode = System.getProperty("mode");
        if (mode.startsWith("seeds")) { seeds(r, concepts, raw, gateSpec, out, Integer.parseInt(System.getProperty("n", "40"))); return; }
        boolean renders = !mode.startsWith("census") && !mode.startsWith("map:");
        List<String> tsv = new ArrayList<>();
        Map<String, BufferedImage[]> shots = new LinkedHashMap<>();
        Map<String, ConceptCensus.Shares> shares = new LinkedHashMap<>();
        Map<String, Palette> shown = new LinkedHashMap<>();
        Map<String, BufferedImage> plans = new LinkedHashMap<>(), maple = new LinkedHashMap<>();
        Map<String, Palette> all = new LinkedHashMap<>(base);
        all.putAll(concepts);
        for (Palette p : all.values()) {
            reset();
            boolean concept = concepts.containsKey(p.id());
            if (concept) {
                apply((Map<?, ?>) ((Map<String, Object>) raw.get(p.id())).get("sig"));
                Garden.apply((Map<?, ?>) ((Map<String, Object>) raw.get(p.id())).get("garden"));
                List<?> gs = (List<?>) gateSpec.get(p.id());
                if (gs != null) com.extantape.waycave.preview.GateDesign.OVERRIDE = gate((Map<?, ?>) gs.get(0));
            }
            boolean show = concept || p.id().equals(COMPARE);
            CavePlan plan = CaveGen.generate(seed, p);
            Census.Report rep = Census.of(plan);
            ConceptCensus.Shares s = ConceptCensus.of(plan);
            shares.put(p.id(), s);
            StringBuilder fam = new StringBuilder();
            s.families().forEach((k, v) -> fam.append(k).append('=').append(Math.round(v * 1000) / 10.0).append(' '));
            tsv.add(String.join("\t", "census", p.id(), fam.toString().trim(),
                String.format("living=%.1f glow=%.1f walk=%.2f walkVisible=%.2f faces=%d", s.living() * 100, rep.glowPerMille(), rep.walkMean(), rep.visibleWalkMean(), rep.faces())));
            StringBuilder top = new StringBuilder();
            s.blocks().entrySet().stream().sorted((x, y) -> Double.compare(y.getValue(), x.getValue()))
                .forEach(e -> top.append(e.getKey()).append(' ').append(Math.round(e.getValue() * 1000) / 10.0).append("; "));
            tsv.add(String.join("\t", "blocks", p.id(), top.toString()));
            double old = 0;
            for (var e : s.blocks().entrySet()) if (OLD.contains(e.getKey())) old += e.getValue();
            OLDSHARE.put(p.id(), old);
            tsv.add(String.join("\t", "oldshare", p.id(), String.format("%.1f%% of visible faces use blocks prominent in Waywillow, Waymaple or rounds 2 to 4", old * 100)));
            LABELS.put(p.id(), p.label());
            if (concept) {
                Map<String, Object> body = (Map<String, Object>) raw.get(p.id());
                IDEAS.put(p.id(), String.valueOf(body.getOrDefault("idea", "")));
                SWATCHES.put(p.id(), ((List<?>) body.getOrDefault("swatch", List.of())).stream().map(String::valueOf).toList());
            }
            tsv.add(String.join("\t", "facts", p.id(), String.valueOf(plan.facts)));
            tsv.add(String.join("\t", "contrast", p.id(), contrast(r, p, plan)));
            if (p.id().equals("waymaple") && renders) {
                BufferedImage ms = r.render(plan, new PlanRender.Views(plan).signature(), false, false);
                maple.put(COMPARE, copy(ms));
                r.save(ms, out, "waymaple-4-signature", "Waymaple: its signature, for comparison");
            }
            if (show) tsv.add(String.join("\t", "checks", p.id(), ConceptCensus.checks(plan)));
            if (show && mode.startsWith("map:")) {
                String[] q = mode.substring(4).split(",");
                System.out.println(p.id() + " map\n" + ConceptCensus.walkMap(plan, Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]), Integer.parseInt(q[3])));
            }
            if (show && mode.contains(":") && !mode.startsWith("map:")) for (String cz : mode.substring(mode.indexOf(':') + 1).split(";")) {
                // Debug: print a few columns around a cell, bottom to top.
                int cx = Integer.parseInt(cz.split(",")[0]), czz = Integer.parseInt(cz.split(",")[1]);
                for (int dx = -1; dx <= 1; dx++) {
                    StringBuilder sb = new StringBuilder(p.id() + " col " + (cx + dx) + "," + czz + ": ");
                    for (int y = 6; y < Integer.getInteger("ctop", 22); y++) sb.append(y).append('=').append(Blocks.name(plan.get(cx + dx, y, czz))).append(' ');
                    System.out.println(sb);
                }
            }
            if (!show || !renders) continue;
            shown.put(p.id(), p);
            PlanRender.Views v = new PlanRender.Views(plan);
            String label = p.label();
            BufferedImage[] im = {r.render(plan, v.ledge(), false, false), r.render(plan, v.floor(), false, false),
                r.render(plan, v.gate(), false, false), r.render(plan, v.signature(), false, false)};
            shots.put(p.id(), new BufferedImage[] {copy(im[0]), copy(im[1]), copy(im[2]), copy(im[3])});
            r.save(im[0], out, p.id() + "-1-ledge", label + ": the cavern from a high ledge");
            r.save(im[1], out, p.id() + "-2-floor", label + ": on the floor among the growth");
            r.save(im[2], out, p.id() + "-3-gate", label + ": the gate, cave end");
            r.save(im[3], out, p.id() + "-4-signature", label + ": its signature");
            plans.put(p.id(), planView(plan, out, p.id(), label));
            if (concept) {
                PlanRender.Cam lc = lookoutCam(plan, v), mc = mapCam(plan, v);
                if (lc != null) r.save(r.render(plan, lc, false, false), out, p.id() + "-6-lookout", label + ": from the Lookout, down into the cavern");
                if (mc != null) r.save(r.render(plan, mc, false, false), out, p.id() + "-7-map-room", label + ": the Map Room and its wall map");
                // Walk-through: stands along the route from the start to chamber two, each looking at the next place.
                int wi = 1;
                for (Object[] w : walk(plan, v)) {
                    BufferedImage wim = r.render(plan, (PlanRender.Cam) w[0], false, false);
                    r.save(wim, out, p.id() + "-walk-" + wi, label + ", walk " + wi + ": " + w[1]);
                    wi++;
                }
                // Gates: the first is in the cave above; the others are the same cave with another signature.
                List<?> gs = (List<?>) gateSpec.get(p.id());
                List<BufferedImage> gl = new ArrayList<>();
                List<String> gn = new ArrayList<>();
                if (gs != null) for (int gi = 0; gi < gs.size(); gi++) {
                    com.extantape.waycave.preview.GateDesign.Signature sg = gate((Map<?, ?>) gs.get(gi));
                    CavePlan gp = plan;
                    if (gi > 0) {
                        com.extantape.waycave.preview.GateDesign.OVERRIDE = sg;
                        gp = CaveGen.generate(seed, p);
                        tsv.add(String.join("\t", "checks", p.id() + "+gate" + (gi + 1), ConceptCensus.checks(gp)));
                    }
                    BufferedImage gimg = gi == 0 ? shots.get(p.id())[2] : r.render(gp, new PlanRender.Views(gp).gate(), false, false);
                    gl.add(copy(gimg));
                    {
                        String[] t = sg.describe().split(" ");
                        String main = t.length > 1 ? t[1].replace('_', ' ') : "";
                        StringBuilder rest = new StringBuilder();
                        String[] roles = {"accent ", "detail ", "lamp ", ""};
                        for (int k = 2; k < t.length; k++) {
                            if (rest.length() > 0) rest.append(", ");
                            rest.append(roles[Math.min(k - 2, roles.length - 1)]).append(t[k].replace('_', ' '));
                        }
                        gn.add(sg.world() + ": " + t[0] + " shape, " + main + "\n" + rest);
                    }
                    tsv.add(String.join("\t", "gate", p.id(), sg.world(), sg.describe()));
                    if (gi > 0) r.save(gimg, out, p.id() + "-3-gate" + (gi + 1), label + ": gate " + (gi + 1) + ", " + sg.world());
                }
                com.extantape.waycave.preview.GateDesign.OVERRIDE = null;
                gateShots.put(p.id(), gl);
                gateNames.put(p.id(), gn);
            }
        }
        java.nio.file.Files.write(new File(out, "results.tsv").toPath(), tsv);
        if (renders) {
            gatesSheet(gateShots, gateNames, out);
            sheet5(shown, shares, shots, gateShots, out);
            colorblind(shown, shots, out);
        }
        java.nio.file.Files.write(new File(out, "overlays.tsv").toPath(), PlanRender.OVERLAYS);
        System.out.println("done " + out);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Contrast, from average texture colors, under normal vision and simulated protan, deutan and tritan vision.

    static final double[][][] CVD = {
        {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}},
        {{0.152286, 1.052583, -0.204868}, {0.114503, 0.786281, 0.099216}, {-0.003882, -0.048116, 1.051998}},
        {{0.367322, 0.860646, -0.227968}, {0.280085, 0.672501, 0.047413}, {-0.011820, 0.042940, 0.968881}},
        {{1.255528, -0.076749, -0.178779}, {-0.078411, 0.930809, 0.147602}, {0.004733, 0.691367, 0.303900}}};
    static final String[] CVD_NAME = {"normal", "protan", "deutan", "tritan"};

    static double[] avg(PlanRender r, String data, int face) {
        String n = Blocks.name(data);
        int[] px = r.load(r.texture(data, face));
        if (px == null) return new double[] {0.5, 0.5, 0.5};
        double R = 0, G = 0, B = 0, A = 0;
        for (int c : px) {
            double al = ((c >>> 24) & 255) / 255.0;
            R += al * PlanRender.lin((c >> 16) & 255); G += al * PlanRender.lin((c >> 8) & 255); B += al * PlanRender.lin(c & 255); A += al;
        }
        if (A == 0) return new double[] {0.5, 0.5, 0.5};
        double[] o = {R / A, G / A, B / A};
        double[] t = tint(n, face);
        for (int i = 0; i < 3; i++) o[i] *= t[i];
        return o;
    }

    /** The game's tint for a block face, as the preview draws it (one fixed biome). */
    static double[] tint(String n, int face) {
        if (PlanRender.grassTint(n) || (n.equals("grass_block") && face == 0)) return new double[] {0.47, 0.75, 0.33};
        if (n.equals("leaf_litter")) return new double[] {0.78, 0.5, 0.26};
        if (n.equals("mangrove_leaves")) return new double[] {0.55, 0.69, 0.15};
        if (n.equals("jungle_leaves") || n.equals("oak_leaves")) return new double[] {0.47, 0.67, 0.18};
        if (n.equals("lily_pad")) return new double[] {0.13, 0.5, 0.19};
        return new double[] {1, 1, 1};
    }

    static double[] mix(PlanRender r, Map<String, Double> w, int face) {
        double[] o = new double[3];
        double t = 0;
        for (var e : w.entrySet()) {
            double[] c = avg(r, "minecraft:" + e.getKey(), face);
            for (int i = 0; i < 3; i++) o[i] += c[i] * e.getValue();
            t += e.getValue();
        }
        for (int i = 0; i < 3; i++) o[i] /= Math.max(1e-9, t);
        return o;
    }

    static double[] blend(double[] x, double[] y, double t) { return new double[] {x[0] * (1 - t) + y[0] * t, x[1] * (1 - t) + y[1] * t, x[2] * (1 - t) + y[2] * t}; }

    static double[] sim(double[] c, int k) {
        double[][] m = CVD[k];
        double[] o = new double[3];
        for (int i = 0; i < 3; i++) o[i] = Math.max(0, Math.min(1, m[i][0] * c[0] + m[i][1] * c[1] + m[i][2] * c[2]));
        return o;
    }

    static double lum(double[] c) { return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]; }

    static double[] lab(double[] c) {
        double X = (0.4124 * c[0] + 0.3576 * c[1] + 0.1805 * c[2]) / 0.95047, Y = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2],
            Z = (0.0193 * c[0] + 0.1192 * c[1] + 0.9505 * c[2]) / 1.08883;
        double fx = f(X), fy = f(Y), fz = f(Z);
        return new double[] {116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)};
    }

    static double f(double t) { return t > 0.008856 ? Math.cbrt(t) : 7.787 * t + 16 / 116.0; }

    static String pair(String name, double[] x, double[] y) {
        StringBuilder sb = new StringBuilder(name).append(':');
        double lx = lum(x), ly = lum(y);
        sb.append(String.format(" lumRatio=%.2f", (Math.max(lx, ly) + 0.05) / (Math.min(lx, ly) + 0.05)));
        for (int k = 0; k < 4; k++) {
            double[] a = lab(sim(x, k)), b = lab(sim(y, k));
            sb.append(String.format(" dE_%s=%.0f", CVD_NAME[k], Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2))));
        }
        return sb.toString();
    }

    static String contrast(PlanRender r, Palette p, CavePlan plan) {
        double[] floor = mix(r, p.floor(), 0), carpet = p.carpet().isEmpty() ? floor : mix(r, p.carpet(), 0);
        double[] path = blend(floor, carpet, p.carpetCover());
        double[] plants = mix(r, p.plants(), 2);
        String border = "";
        if (Garden.ON) {
            // Round 5: the path block itself against what a walker sees beside it, counted from the plan: the top
            // face of the ground and the side of any plant in the cells that border a paved cell.
            path = avg(r, "minecraft:" + Garden.PATH, 0);
            Map<String, Double> side = new LinkedHashMap<>();
            java.util.Set<String> paved = paths();
            for (int x = 1; x < plan.w - 1; x++) for (int z = 1; z < plan.d - 1; z++) {
                String[] b = {null};
                surface(plan, x, z, b);
                if (b[0] == null || !paved.contains(b[0])) continue;
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    String[] nb = {null};
                    double hy = surface(plan, x + d[0], z + d[1], nb)[0];
                    if (nb[0] == null || paved.contains(nb[0]) || "water".equals(nb[0])) continue;
                    String above = plan.get(x + d[0], (int) Math.floor(hy) + (hy % 1 == 0 ? 0 : 1), z + d[1]);
                    String an = Blocks.name(above);
                    if (!above.equals(Blocks.AIR) && !an.equals("light") && Blocks.passable(above)) side.merge(an, 1.0, Double::sum);
                    else side.merge(nb[0], 1.0, Double::sum);
                }
            }
            if (!side.isEmpty()) {
                double tot = side.values().stream().mapToDouble(Double::doubleValue).sum();
                double[] o = new double[3];
                for (var e : side.entrySet()) {
                    int face = Blocks.passable("minecraft:" + e.getKey()) ? 2 : 0;
                    double[] c = avg(r, "minecraft:" + e.getKey() + (Garden.TWO_HIGH.contains(e.getKey()) ? "[half=lower]" : ""), face);
                    for (int i = 0; i < 3; i++) o[i] += c[i] * e.getValue() / tot;
                }
                plants = o;
                StringBuilder sb = new StringBuilder(" | border:");
                side.entrySet().stream().sorted((x, y) -> Double.compare(y.getValue(), x.getValue())).limit(6)
                    .forEach(e -> sb.append(' ').append(e.getKey()).append('=').append(Math.round(e.getValue() * 100 / tot)).append('%'));
                border = sb.toString();
            }
        }
        double[] lip = avg(r, "minecraft:" + p.lip(), 2);
        Map<String, Double> rock = new LinkedHashMap<>();
        for (String s : p.strata()) rock.merge(s, 1.0, Double::sum);
        double[] wall = mix(r, rock, 2);
        Map<String, Double> gate = new LinkedHashMap<>();
        ConceptCensus.gateBlocks(plan).forEach((k, v) -> gate.merge(Blocks.name(k), (double) v, Double::sum));
        double[] gateC = mix(r, gate, 2);
        return String.join(" | ", pair("path-vs-plants", path, plants), pair("path-vs-wall", path, wall), pair("lip-vs-path", lip, path),
            pair("gate-vs-wall", gateC, wall)) + String.format(" | pathLum=%.3f", lum(path)) + border;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Plan view (v3): the floor from above, by height, with the paths, slabs, water and destinations.

    static final String COMPARE = "waywillow";
    static java.util.Set<String> paths() {
        java.util.Set<String> s = new java.util.HashSet<>(List.of(Garden.PATH, Garden.SLAB, Garden.TUNNEL_SLAB));
        s.addAll(Garden.PATH_MIX.keySet());
        return s;
    }

    /** Height of the lowest standing surface in a column, or NaN for solid rock. Also returns the surface block. */
    static double[] surface(CavePlan p, int x, int z, String[] blockOut) {
        for (int y = 1; y < p.h - 1; y++) {
            String b = p.get(x, y, z);
            if (p.isVoid(x, y, z) || Blocks.passable(b) || Blocks.water(b) || b.equals("minecraft:air")) continue;
            String above = p.get(x, y + 1, z);
            if (!(Blocks.passable(above) || Blocks.water(above))) continue;
            blockOut[0] = Blocks.water(above) ? "water" : Blocks.name(b);
            return new double[] {y + Blocks.top(b)};
        }
        return new double[] {Double.NaN};
    }

    static int rgb(double r, double g, double b) {
        return 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    static int clamp(double v) { return (int) Math.max(0, Math.min(255, Math.round(v))); }

    static BufferedImage planView(CavePlan p, File out, String id, String label) throws Exception {
        int k = 6, legend = 110;
        double[][] h = new double[p.w][p.d];
        String[][] blk = new String[p.w][p.d];
        double lo = 1e9, hi = -1e9;
        for (int x = 0; x < p.w; x++) for (int z = 0; z < p.d; z++) {
            String[] b = {null};
            h[x][z] = surface(p, x, z, b)[0];
            blk[x][z] = b[0];
            if (!Double.isNaN(h[x][z]) && !"water".equals(b[0])) { lo = Math.min(lo, h[x][z]); hi = Math.max(hi, h[x][z]); }
        }
        // Heights shown over the main floor only: the band from the lowest floor up 9 blocks; ledges above read as rock.
        double top = lo + 9;
        BufferedImage img = new BufferedImage(p.w * k, p.d * k + legend, BufferedImage.TYPE_INT_RGB);
        File f = new File(out, id + "-5-plan.png");
        for (int x = 0; x < p.w; x++) for (int z = 0; z < p.d; z++) {
            double v = h[x][z];
            int c;
            String b = blk[x][z];
            if (Double.isNaN(v) || v > top + 0.01) c = 0xFF26242A;
            else if ("water".equals(b)) c = 0xFF3C78C8;
            else {
                double t = Math.max(0, Math.min(1, (v - lo) / 6.0));
                // Low ground deep green, high ground pale sage, in even steps a color-blind reader can still order by lightness.
                double r = 40 + 150 * t, g = 85 + 130 * t, bl = 45 + 105 * t;
                if (paths().contains(b)) { r = 214; g = 178; bl = 120; if (b.endsWith("_slab")) { r = 246; g = 226; bl = 178; } }
                // Hillshade from the north-west.
                double nx = (x > 0 && !Double.isNaN(h[x - 1][z]) ? h[x - 1][z] : v) - v, nz = (z > 0 && !Double.isNaN(h[x][z - 1]) ? h[x][z - 1] : v) - v;
                double shade = Math.max(0.7, Math.min(1.15, 1 - 0.12 * (nx + nz)));
                c = rgb(r * shade, g * shade, bl * shade);
            }
            for (int i = 0; i < k; i++) for (int j = 0; j < k; j++) img.setRGB(x * k + i, z * k + j, c);
        }
        // Contour lines: a dark edge wherever the next cell is a full block different (a half step is drawn lighter).
        for (int x = 0; x < p.w - 1; x++) for (int z = 0; z < p.d - 1; z++) {
            if (Double.isNaN(h[x][z]) || h[x][z] > top) continue;
            for (int[] d : new int[][] {{1, 0}, {0, 1}}) {
                double o = h[x + d[0]][z + d[1]];
                if (Double.isNaN(o) || o > top) continue;
                double diff = Math.abs(o - h[x][z]);
                if (diff < 0.4) continue;
                int col = diff >= 0.99 ? 0xFF1B2A1B : 0xFF6A7A5A;
                if (d[0] == 1) for (int j = 0; j < k; j++) img.setRGB(x * k + k - 1, z * k + j, col);
                else for (int i = 0; i < k; i++) img.setRGB(x * k + i, z * k + k - 1, col);
            }
        }
        String[][] marks = {{"spawn", "start"}, {"welcome sign", "sign"}, {"gate", "gate"}, {"passage mouth", "passage"}, {"chamber two", "chamber two"}};
        List<int[]> placed = new ArrayList<>();
        for (String[] m : marks) {
            int[] t = p.targets.get(m[0]);
            if (t == null) continue;
            int ty = t[2] * k + 8;
            // Labels for targets close together stack instead of overlapping.
            for (int[] q : placed) if (Math.abs(q[0] - t[0] * k) < 150 && Math.abs(q[1] - ty) < 24) ty = q[1] + 24;
            placed.add(new int[] {t[0] * k, ty});
            PlanRender.disc(img, t[0] * k + k / 2, t[2] * k + k / 2, 9, 0xFF101010);
            PlanRender.disc(img, t[0] * k + k / 2, t[2] * k + k / 2, 7, 0xFFFFFFFF);
            PlanRender.text(f, t[0] * k + 14, ty, 20, true, "ffffff", m[1]);
        }
        int ly = p.d * k;
        PlanRender.fill(img, 0, ly, img.getWidth(), legend, 0xFF17171C);
        int[][] keys = {{0xFF285530}, {0xFF6E9B66}, {0xFFBED7AA}, {0xFFD6B278}, {0xFFF6E2B2}, {0xFF3C78C8}, {0xFF26242A}};
        String[] names = {"low", "mid", "high", "path", "half step", "water", "rock or ledge"};
        int lx = 16;
        for (int i = 0; i < keys.length; i++) {
            PlanRender.fill(img, lx, ly + 18, 28, 28, keys[i][0]);
            PlanRender.text(f, lx + 36, ly + 40, 20, false, "e6e6e6", names[i]);
            lx += 36 + 14 * names[i].length() + 34;
        }
        PlanRender.text(f, 16, ly + 88, 20, false, "c8c8c8", label + ": floor from above. Dark lines are one-block rises, faint ones half steps. Floor spans "
            + Math.round(hi > top ? top - lo : hi - lo) + " blocks.");
        ImageIO.write(img, "png", f);
        System.out.println(f);
        BufferedImage c = new BufferedImage(img.getWidth(), p.d * k, BufferedImage.TYPE_INT_RGB);
        c.getGraphics().drawImage(img, 0, 0, null);
        return c;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Sheets

    /** v3 sheet: one row each for Waywillow and the variations. Ledge view large, floor and gate beside it, then the plan. */
    static void sheet3(Map<String, Palette> rows, Map<String, ConceptCensus.Shares> shares, Map<String, BufferedImage[]> shots,
                       Map<String, BufferedImage> plans, Map<String, BufferedImage> maple, File out) throws Exception {
        int pad = 24, big = 960, bigH = big * 666 / 1280, sh = (bigH - 24) / 3, sw = sh * 1280 / 666, pw = 700, ph = pw * 124 / 176;
        int W = pad + big + 12 + sw + 12 + pw + pad, head = 70, rowH = head + Math.max(bigH, ph) + 16 + 36 + 50;
        int H = 130 + rows.size() * rowH + pad;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        PlanRender.fill(img, 0, 0, W, H, 0xFF17171C);
        File f = new File(out, "sheet.png");
        PlanRender.text(f, pad, 58, 44, true, "ffffff", "Waycave v4: a warm lush garden, lead and alternate, beside Waywillow and Waymaple");
        PlanRender.text(f, pad, 104, 24, false, "c8c8c8", "Block-plan renders, not game screenshots. Same seed in every row. Beside each ledge view: floor, willow, maple, plan. Bar: share of visible faces by color.");
        int y = 130;
        for (Palette p : rows.values()) {
            BufferedImage[] s = shots.get(p.id());
            PlanRender.text(f, pad, y + 54, 48, true, p.id().equals(COMPARE) ? "c8c8c8" : "ffd27a", p.label());
            int iy = y + head;
            PlanRender.scaleInto(img, pad, iy, big, bigH, s[0], 0, 0, 1280, 666);
            PlanRender.scaleInto(img, pad + big + 12, iy, sw, sh, s[1], 0, 0, 1280, 666);
            PlanRender.scaleInto(img, pad + big + 12, iy + sh + 12, sw, sh, s[3], 0, 0, 1280, 666);
            BufferedImage mm = maple.get(p.id());
            if (mm != null) PlanRender.scaleInto(img, pad + big + 12, iy + 2 * (sh + 12), sw, sh, mm, 0, 0, 1280, 666);
            BufferedImage pl = plans.get(p.id());
            PlanRender.scaleInto(img, pad + big + 12 + sw + 12, iy, pw, ph, pl, 0, 0, pl.getWidth(), pl.getHeight());
            int by = iy + Math.max(bigH, ph) + 16, bx = pad, bw = W - 2 * pad;
            StringBuilder line = new StringBuilder("What you see: ");
            Map<String, Double> fam = shares.get(p.id()).families();
            for (String k : ConceptCensus.FAMILIES) {
                double v = fam.getOrDefault(k, 0.0);
                int w = (int) Math.round(v * bw);
                PlanRender.fill(img, bx, by, w, 36, 0xFF000000 | FAM_RGB.get(k));
                bx += w;
                if (v >= 0.01) line.append(k).append(' ').append(Math.round(v * 100)).append("%  ");
            }
            line.append(" living ").append(Math.round(shares.get(p.id()).living() * 100)).append('%');
            PlanRender.text(f, pad, by + 36 + 38, 28, false, "e6e6e6", line.toString().trim());
            y += rowH;
        }
        ImageIO.write(img, "png", f);
    }

    static final Map<String, Integer> FAM_RGB = Map.of("green", 0x4f9a3a, "red", 0xb8322a, "orange", 0xe0802a, "gold", 0xd9b23c,
        "grey", 0x8a8a8a, "brown", 0x7a5232, "pale", 0xe6e1d3, "teal", 0x2aa198, "pink", 0xd98cb3);

    static void sheet(Map<String, Palette> concepts, Map<String, ConceptCensus.Shares> shares, Map<String, BufferedImage[]> shots, File out) throws Exception {
        int W = 1600, pad = 24, head = 100, big = 1060, bigH = big * 666 / 1280, sw = W - 2 * pad - big - 16, sh = (bigH - 12) / 2;
        int rowH = head + bigH + 16 + 44 + 70;
        int H = 120 + concepts.size() * rowH + pad;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        PlanRender.fill(img, 0, 0, W, H, 0xFF17171C);
        File f = new File(out, "concepts-sheet.png");
        PlanRender.text(f, pad, 60, 46, true, "ffffff", "Waycave shared palette: four concepts");
        PlanRender.text(f, pad, 100, 26, false, "c8c8c8", "Renders from the block plan, not game screenshots. Same cave and seed for all four.");
        int y = 120;
        for (Palette p : concepts.values()) {
            BufferedImage[] s = shots.get(p.id());
            String[] parts = p.label().split(" ", 2);
            PlanRender.text(f, pad, y + 74, 72, true, "ffd27a", parts[0]);
            PlanRender.text(f, pad + 80, y + 70, 56, true, "ffffff", parts[1]);
            int iy = y + head;
            PlanRender.scaleInto(img, pad, iy, big, bigH, s[0], 0, 0, 1280, 666);
            PlanRender.scaleInto(img, pad + big + 16, iy, sw, sh, s[1], 0, 0, 1280, 666);
            PlanRender.scaleInto(img, pad + big + 16, iy + sh + 12, sw, sh, s[3], 0, 0, 1280, 666);
            // A stacked bar of what you see, by color family, with the numbers written under it.
            int by = iy + bigH + 16, bx = pad, bw = W - 2 * pad;
            StringBuilder line = new StringBuilder();
            Map<String, Double> fam = shares.get(p.id()).families();
            for (String k : ConceptCensus.FAMILIES) {
                double v = fam.getOrDefault(k, 0.0);
                int w = (int) Math.round(v * bw);
                PlanRender.fill(img, bx, by, w, 40, 0xFF000000 | FAM_RGB.get(k));
                bx += w;
                if (v >= 0.02) line.append(k).append(' ').append(Math.round(v * 100)).append("  ");
            }
            PlanRender.text(f, pad, by + 40 + 46, 36, false, "e6e6e6", line.toString().trim());
            y += rowH;
        }
        ImageIO.write(img, "png", f);
    }

    static void colorblind(Map<String, Palette> concepts, Map<String, BufferedImage[]> shots, File out) throws Exception {
        int cw = 640, ch = 333, pad = 12, top = 90, lab = 44;
        int W = pad + 4 * (cw + pad), H = top + concepts.size() * (ch + lab + pad) + pad;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        PlanRender.fill(img, 0, 0, W, H, 0xFF17171C);
        File f = new File(out, "colorblind-check.png");
        PlanRender.text(f, pad, 46, 36, true, "ffffff", "Floor view as seen with typical vision and three kinds of color blindness (simulated)");
        String[] names = {"Typical vision", "Protan (red-weak)", "Deutan (green-weak)", "Tritan (blue-weak)"};
        int row = 0;
        for (Palette p : concepts.values()) {
            BufferedImage src = shots.get(p.id())[1];
            int y = top + row * (ch + lab + pad);
            for (int k = 0; k < 4; k++) {
                int x = pad + k * (cw + pad);
                BufferedImage cell = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_RGB);
                PlanRender.scaleInto(cell, 0, 0, cw, ch, src, 0, 0, 1280, 666);
                for (int yy = 0; yy < ch; yy++) for (int xx = 0; xx < cw; xx++) {
                    int c = cell.getRGB(xx, yy);
                    double[] l = {PlanRender.lin((c >> 16) & 255), PlanRender.lin((c >> 8) & 255), PlanRender.lin(c & 255)};
                    double[] s = sim(l, k);
                    img.setRGB(x + xx, y + lab + yy, (enc(s[0]) << 16) | (enc(s[1]) << 8) | enc(s[2]));
                }
                PlanRender.text(f, x, y + 34, 28, true, "ffffff", p.label() + ", " + names[k]);
            }
            row++;
        }
        ImageIO.write(img, "png", f);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Measured texture colors in OKLab: mean L, chroma C, hue h (degrees), and the lightness spread across the texture's
    // pixels (how busy it reads up close). Face 2 is the side, face 0 the top; tinted plants use the preview's tint.

    static final String[] SWATCH = {"moss_block:0", "moss_carpet:0", "pale_moss_block:0", "pale_moss_carpet:0", "pale_hanging_moss:2",
        "stone:2", "andesite:2", "polished_andesite:0", "tuff:2", "polished_tuff:0", "tuff_bricks:2", "cobblestone:2", "mossy_cobblestone:2",
        "mossy_stone_bricks:2", "stone_bricks:2", "calcite:2", "deepslate:2", "cobbled_deepslate:2", "granite:2", "polished_granite:0",
        "dripstone_block:2", "rooted_dirt:0", "coarse_dirt:0", "dirt:0", "packed_mud:0", "mud_bricks:0", "podzol:0", "dirt_path:0", "grass_block:0",
        "terracotta:2", "brown_terracotta:2", "orange_terracotta:2", "red_terracotta:2", "green_terracotta:2", "resin_block:2",
        "fern:2", "short_grass:2", "large_fern:2", "tall_grass:2", "bush:2", "azalea_leaves:2", "flowering_azalea_leaves:2", "azalea:2", "flowering_azalea:2",
        "firefly_bush:2", "leaf_litter:0", "cave_vines:2", "glow_lichen:2", "spore_blossom:2", "small_dripleaf:2",
        "torchflower:2", "poppy:2", "red_tulip:2", "orange_tulip:2", "rose_bush:2", "peony:2", "crimson_roots:2", "red_mushroom:2", "crimson_fungus:2",
        "shroomlight:2", "ochre_froglight:2", "verdant_froglight:2", "pearlescent_froglight:2", "sea_lantern:2", "red_mushroom_block:2",
        "nether_wart_block:2", "pale_oak_wood:2", "cherry_leaves:2", "mossy_cobblestone_wall:2", "tuff_wall:2", "short_dry_grass:2"};

    static double[] oklab(double[] c) {
        double l = Math.cbrt(0.4122214708 * c[0] + 0.5363325363 * c[1] + 0.0514459929 * c[2]);
        double m = Math.cbrt(0.2119034982 * c[0] + 0.6806995451 * c[1] + 0.1073969566 * c[2]);
        double s = Math.cbrt(0.0883024619 * c[0] + 0.2817188376 * c[1] + 0.6299787005 * c[2]);
        return new double[] {0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
    }

    static void swatch(PlanRender r, File out) throws Exception {
        List<String> rows = new ArrayList<>();
        rows.add("block\tface\tL\tC\th\tLspread\thex\tbloom (non-green pixels)");
        double[] bl = new double[4];
        for (String e : SWATCH) {
            String n = e.substring(0, e.indexOf(':'));
            int face = Integer.parseInt(e.substring(e.indexOf(':') + 1));
            String data = "minecraft:" + n + (n.equals("cave_vines") ? "[berries=true]" : n.equals("large_fern") || n.equals("tall_grass") || n.equals("rose_bush") || n.equals("peony") ? "[half=upper]" : "");
            double[] c = avg(r, data, face);
            double[] o = oklab(c);
            int[] px = r.load(r.texture(data, face));
            double s1 = 0, s2 = 0, k = 0;
            double[] tint = {c[0], c[1], c[2]};
            if (px != null) {
                double[] untinted = rawAvg(px);
                for (int p : px) {
                    double al = ((p >>> 24) & 255) / 255.0;
                    if (al < 0.5) continue;
                    double[] q = {PlanRender.lin((p >> 16) & 255) * tint[0] / Math.max(1e-6, untinted[0]), PlanRender.lin((p >> 8) & 255) * tint[1] / Math.max(1e-6, untinted[1]),
                        PlanRender.lin(p & 255) * tint[2] / Math.max(1e-6, untinted[2])};
                    double[] ql = oklab(q);
                    double L = ql[0];
                    s1 += L; s2 += L * L; k++;
                    double qh = (Math.toDegrees(Math.atan2(ql[2], ql[1])) + 360) % 360;
                    if (Math.hypot(ql[1], ql[2]) > 0.06 && (qh < 95 || qh > 165)) { bl[0] += ql[0]; bl[1] += ql[1]; bl[2] += ql[2]; bl[3]++; }
                }
            }
            double sd = k > 0 ? Math.sqrt(Math.max(0, s2 / k - (s1 / k) * (s1 / k))) : 0;
            double C = Math.hypot(o[1], o[2]), h = (Math.toDegrees(Math.atan2(o[2], o[1])) + 360) % 360;
            String bloom = bl[3] >= 8 ? String.format("L%.2f C%.2f h%.0f (%d px)", bl[0] / bl[3], Math.hypot(bl[1], bl[2]) / bl[3],
                (Math.toDegrees(Math.atan2(bl[2], bl[1])) + 360) % 360, (int) bl[3]) : "";
            rows.add(String.format("%s\t%d\t%.3f\t%.3f\t%.0f\t%.3f\t%02x%02x%02x\t%s", n, face, o[0], C, h, sd, enc(c[0]), enc(c[1]), enc(c[2]), bloom));
            bl[0] = bl[1] = bl[2] = bl[3] = 0;
        }
        java.nio.file.Files.write(new File(out, "swatch.tsv").toPath(), rows);
        rows.forEach(System.out::println);
    }

    static double[] rawAvg(int[] px) {
        double R = 0, G = 0, B = 0, A = 0;
        for (int c : px) {
            double al = ((c >>> 24) & 255) / 255.0;
            R += al * PlanRender.lin((c >> 16) & 255); G += al * PlanRender.lin((c >> 8) & 255); B += al * PlanRender.lin(c & 255); A += al;
        }
        return A == 0 ? new double[] {1, 1, 1} : new double[] {R / A, G / A, B / A};
    }

    static int enc(double v) { return (int) Math.round(255 * Math.pow(Math.max(0, Math.min(1, v)), 1 / 2.2)); }

    static com.extantape.waycave.preview.GateDesign.Signature gate(Map<?, ?> m) {
        return new com.extantape.waycave.preview.GateDesign.Signature(String.valueOf(m.get("world")), String.valueOf(m.get("shape")),
            String.valueOf(m.get("main")), String.valueOf(m.get("accent")), String.valueOf(m.get("keystone")),
            String.valueOf(m.get("detail")), String.valueOf(m.get("glass")));
    }

    /**
     * Walk-through cameras: from the start, on toward each place in turn, standing 7 to 13 blocks short of it with a
     * clear line of sight, as a player would see it coming. Then the passage looking toward chamber two.
     */
    static List<Object[]> walk(CavePlan p, PlanRender.Views v) {
        List<Object[]> out = new ArrayList<>();
        Checks.Result r = Checks.reach(Checks.of(p), p.spawn, false, 1, p.h - 2);
        String[] sc = String.valueOf(p.facts.getOrDefault("signature center", p.facts.get("landmark at") + ",30")).split(",");
        double[][] goals = new double[5][];
        String[] why = {"from the start, the welcome sign and the cavern opening up", "coming up to the signature tree",
            "the gate seen across the garden", "heading for the passage", "chamber two, the first side cavern"};
        int[] ws = p.targets.get("welcome sign"), g = p.gate, pm = p.targets.get("passage mouth"), c2 = p.targets.get("chamber two");
        goals[0] = ws == null ? null : new double[] {ws[0] + 0.5, ws[1] + 1.5, ws[2] + 0.5};
        goals[1] = new double[] {Double.parseDouble(sc[0]) + 0.5, Double.parseDouble(sc.length > 2 ? sc[1] : "20") + 2, Double.parseDouble(sc[sc.length - 1]) + 0.5};
        goals[2] = g == null ? null : new double[] {g[0] + 0.5, g[1] + 3.5, g[2] + 0.5};
        goals[3] = pm == null ? null : new double[] {pm[0] + 0.5, pm[1] + 1.5, pm[2] + 0.5};
        goals[4] = c2 == null ? null : new double[] {c2[0] + 0.5, c2[1] + 1.5, c2[2] + 0.5};
        for (int i = 0; i < goals.length; i++) {
            double[] t = goals[i];
            if (t == null) continue;
            Checks.Stand best = null;
            double bestScore = -1e9;
            for (Checks.Stand s : r.reached().values()) {
                double d = Math.hypot(s.x() + 0.5 - t[0], s.z() + 0.5 - t[2]);
                if (d < 7 || d > 13) continue;
                if (i < 3 && s.x() >= p.protectedFromX - 8) continue;
                String under = Blocks.name(p.get(s.x(), s.fy(), s.z())), below = Blocks.name(p.get(s.x(), s.fy() - 1, s.z()));
                boolean paved = under.equals(Garden.PATH) || under.equals(Garden.SLAB) || under.equals(Garden.TUNNEL_SLAB)
                    || below.equals(Garden.PATH) || below.equals(Garden.SLAB) || below.equals(Garden.TUNNEL_SLAB);
                double score = v.clearLine(s.x() + 0.5, s.sh() + 1.62, s.z() + 0.5, t[0], t[1], t[2]) * 40 + (paved ? 8 : 0) - Math.abs(d - 10)
                    + ((s.x() * 31 + s.z() * 17) % 7) * 0.01;
                if (score > bestScore) { bestScore = score; best = s; }
            }
            if (best == null) continue;
            out.add(new Object[] {v.look(best.x() + 0.5, best.sh() + 1.62, best.z() + 0.5, t[0], t[1] + 0.5, t[2], 80), why[i]});
        }
        out.add(new Object[] {v.passage(), "inside the passage, looking on"});
        return out;
    }

    /** All gates side by side, one row per design. */
    static void gatesSheet(Map<String, List<BufferedImage>> shots, Map<String, List<String>> names, File out) throws Exception {
        int cw = 760, ch = cw * 666 / 1280, pad = 20, top = 110, lab = 64;
        int cols = 0;
        for (var l : shots.values()) cols = Math.max(cols, l.size());
        if (cols == 0) return;
        int W = pad + cols * (cw + pad), H = top + shots.size() * (ch + lab + 74) + pad;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        PlanRender.fill(img, 0, 0, W, H, 0xFF17171C);
        File f = new File(out, "gates.png");
        PlanRender.text(f, pad, 54, 40, true, "ffffff", "Waygrove round 6: three gates for each design");
        PlanRender.text(f, pad, 92, 22, false, "c8c8c8", "Cave end of each gate, in the same cavern. World names are placeholders. Every gate has its own outline and main block.");
        int y = top;
        for (var e : shots.entrySet()) {
            List<BufferedImage> l = e.getValue();
            List<String> n = names.get(e.getKey());
            PlanRender.text(f, pad, y + 36, 30, true, "ffd27a", LABELS.getOrDefault(e.getKey(), e.getKey()));
            for (int i = 0; i < l.size(); i++) {
                int x = pad + i * (cw + pad);
                PlanRender.scaleInto(img, x, y + lab, cw, ch, l.get(i), 0, 0, 1280, 666);
                String[] ln = n.get(i).split("\n");
                PlanRender.text(f, x, y + lab + ch + 30, 20, true, "e6e6e6", ln[0]);
                if (ln.length > 1) PlanRender.text(f, x, y + lab + ch + 56, 18, false, "c8c8c8", ln[1]);
            }
            y += ch + lab + 74;
        }
        ImageIO.write(img, "png", f);
    }

    static final Map<String, String> LABELS = new LinkedHashMap<>();

    static final java.util.Set<String> OLD = java.util.Set.of("stone", "moss_block", "pale_hanging_moss", "andesite", "tuff",
        "mossy_cobblestone", "cave_vines", "cave_vines_plant", "moss_carpet", "cobblestone", "glow_lichen", "azalea_leaves", "mossy_cobblestone_wall",
        "pale_oak_wood", "flowering_azalea", "fern", "calcite", "deepslate", "sandstone", "green_terracotta", "hanging_roots", "red_sandstone",
        "white_terracotta", "smooth_sandstone", "orange_terracotta", "red_terracotta", "leaf_litter", "granite", "packed_mud",
        "red_sandstone_wall", "nether_wart_block", "pointed_dripstone", "red_mushroom", "red_mushroom_block", "ochre_froglight",
        "shroomlight", "brown_terracotta", "mushroom_stem", "brown_mushroom", "crimson_roots", "dripstone_block", "terracotta",
        "mud_brick_wall", "large_fern", "weeping_vines", "weeping_vines_plant", "mud_bricks", "mangrove_wood", "rose_bush");
    static final Map<String, Double> OLDSHARE = new LinkedHashMap<>();
    static final Map<String, String> IDEAS = new LinkedHashMap<>();
    static final Map<String, List<String>> SWATCHES = new LinkedHashMap<>();

    /** Draws a block's texture, tinted as the preview tints it, into a square. */
    static void tile(BufferedImage img, PlanRender r, String name, int x0, int y0, int size) {
        int face = name.endsWith(":top") ? 0 : 2;
        String n = name.replace(":top", "");
        String data = "minecraft:" + n + (Garden.TWO_HIGH.contains(n) ? "[half=upper]" : "");
        int[] px = r.load(r.texture(data, face));
        double[] t = tint(n, face);
        PlanRender.fill(img, x0, y0, size, size, 0xFF2A2A30);
        if (px == null) return;
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int c = px[(y * 16 / size) * 16 + x * 16 / size];
            double al = ((c >>> 24) & 255) / 255.0;
            if (al < 0.5) continue;
            double[] l = {PlanRender.lin((c >> 16) & 255) * t[0], PlanRender.lin((c >> 8) & 255) * t[1], PlanRender.lin(c & 255) * t[2]};
            img.setRGB(x0 + x, y0 + y, 0xFF000000 | (enc(l[0]) << 16) | (enc(l[1]) << 8) | enc(l[2]));
        }
    }

    static PlanRender RENDER;

    /**
     * Round 5 sheet: one row per design, ledge view large, then floor, signature and gate, a swatch strip of the hero
     * blocks, and the census bar. Waywillow last, as the reference.
     */
    static void sheet5(Map<String, Palette> rows, Map<String, ConceptCensus.Shares> shares, Map<String, BufferedImage[]> shots,
                       Map<String, List<BufferedImage>> gates, File out) throws Exception {
        int pad = 24, big = 1000, bigH = big * 666 / 1280, sh = (bigH - 24) / 3, sw = sh * 1280 / 666;
        int W = pad + big + 12 + sw + pad, head = 96, sws = 54, rowH = head + bigH + 16 + sws + 40 + 36 + 50;
        java.util.List<Palette> order = new ArrayList<>();
        for (Palette p : rows.values()) if (!p.id().equals(COMPARE)) order.add(p);
        for (Palette p : rows.values()) if (p.id().equals(COMPARE)) order.add(p);
        int H = 140 + order.size() * rowH + pad;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        PlanRender.fill(img, 0, 0, W, H, 0xFF17171C);
        File f = new File(out, "sheet.png");
        PlanRender.text(f, pad, 58, 44, true, "ffffff", "Waygrove round 6: both designs, with Waywillow for reference");
        PlanRender.text(f, pad, 104, 22, false, "c8c8c8", "Block-plan renders, not game screenshots. Same seed in every row. Big: ledge. Right: floor, signature, gate. Bar: share of visible faces.");
        int y = 140;
        for (Palette p : order) {
            BufferedImage[] s = shots.get(p.id());
            boolean ref = p.id().equals(COMPARE);
            PlanRender.text(f, pad, y + 50, 46, true, ref ? "c8c8c8" : "ffd27a", ref ? p.label() + " (reference, round 1)" : p.label());
            PlanRender.text(f, pad, y + 84, 22, false, "dcdcdc", ref ? "The calm green cave the owner liked. Shown for comparison only." : IDEAS.getOrDefault(p.id(), ""));
            int iy = y + head;
            PlanRender.scaleInto(img, pad, iy, big, bigH, s[0], 0, 0, 1280, 666);
            PlanRender.scaleInto(img, pad + big + 12, iy, sw, sh, s[1], 0, 0, 1280, 666);
            PlanRender.scaleInto(img, pad + big + 12, iy + sh + 12, sw, sh, s[3], 0, 0, 1280, 666);
            PlanRender.scaleInto(img, pad + big + 12, iy + 2 * (sh + 12), sw, sh, s[2], 0, 0, 1280, 666);
            int sy = iy + bigH + 16, sx = pad;
            for (String b : SWATCHES.getOrDefault(p.id(), List.of())) {
                tile(img, RENDER, b, sx, sy, sws);
                sx += sws + 6;
            }
            if (!SWATCHES.containsKey(p.id())) PlanRender.text(f, pad, sy + 34, 20, false, "a0a0a0", "Waywillow's own palette (stone, moss, pale oak, glow lichen).");
            int by = sy + sws + 14, bx = pad, bw = W - 2 * pad;
            StringBuilder line = new StringBuilder("What you see: ");
            Map<String, Double> fam = shares.get(p.id()).families();
            for (String k : ConceptCensus.FAMILIES) {
                double v = fam.getOrDefault(k, 0.0);
                int w = (int) Math.round(v * bw);
                PlanRender.fill(img, bx, by, w, 36, 0xFF000000 | FAM_RGB.get(k));
                bx += w;
                if (v >= 0.01) line.append(k).append(' ').append(Math.round(v * 100)).append("%  ");
            }
            line.append(" living ").append(Math.round(shares.get(p.id()).living() * 100)).append('%');
            if (!ref) line.append(",  old blocks ").append(Math.round(OLDSHARE.getOrDefault(p.id(), 0.0) * 100)).append('%');
            PlanRender.text(f, pad, by + 36 + 36, 26, false, "e6e6e6", line.toString().trim());
            y += rowH;
        }
        ImageIO.write(img, "png", f);
    }
    // ---------------------------------------------------------------------------------------------------------------
    // Round 6: the Lookout and Map Room cameras, and the many-seed check.

    static PlanRender.Cam lookoutCam(CavePlan p, PlanRender.Views v) {
        int[] t = p.targets.get("lookout");
        if (t == null) return null;
        double cx = 58.5, cz = 64.5, dx = cx - t[0], dz = cz - t[2], d = Math.hypot(dx, dz);
        // Standing at the back of the shelf, eye height, looking over the rail toward the middle of the cavern.
        double sx = t[0] + 0.5 - dx / d * 1.5, sz = t[2] + 0.5 - dz / d * 1.5;
        return v.look(sx, t[1] + 1.62, sz, cx, t[1] - 4, cz, 80);
    }

    static PlanRender.Cam mapCam(CavePlan p, PlanRender.Views v) {
        int[] t = p.targets.get("map room");
        if (t == null) return null;
        return v.look(t[0] + 0.5, t[1] + 1.62, t[2] + 1.5, t[0] + 0.5, t[1] + 4.5, t[2] - 7, 78);
    }

    static final java.util.regex.Pattern NUM = java.util.regex.Pattern.compile("(targetsMissedWalking|hazards|darkSpots|zoneProblems|drops)=(\\d+)");

    /**
     * Builds each concept on n seeds, runs the walk, light, hazard and zone checks on every one, and renders the same
     * views for the first three seeds side by side.
     */
    @SuppressWarnings("unchecked")
    static void seeds(PlanRender r, Map<String, Palette> concepts, Map<String, Object> raw, Map<String, Object> gateSpec, File out, int n) throws Exception {
        List<String> tsv = new ArrayList<>();
        List<String> summary = new ArrayList<>();
        Map<String, List<BufferedImage[]>> shots = new LinkedHashMap<>();
        Map<String, List<Long>> shotSeeds = new LinkedHashMap<>();
        tsv.add("palette\tseed\tok\tmissing\ttargetsMissedWalking\thazards\tdarkSpots\tzoneProblems\tdrops\tlookout\tmapRoom\tfacts\tchecks");
        for (Palette p : concepts.values()) {
            int ok = 0, built = 0;
            Map<String, Integer> fails = new LinkedHashMap<>();
            List<BufferedImage[]> sl = new ArrayList<>();
            List<Long> ss = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                long seed = 20261129L + i * 7919L;
                String only = System.getProperty("seedlist", ""); // debug: rerun named seeds only
                if (!only.isBlank() && !java.util.Arrays.asList(only.split(",")).contains("" + seed)) continue;
                reset();
                apply((Map<?, ?>) ((Map<String, Object>) raw.get(p.id())).get("sig"));
                Garden.apply((Map<?, ?>) ((Map<String, Object>) raw.get(p.id())).get("garden"));
                List<?> gs = (List<?>) gateSpec.get(p.id());
                if (gs != null) com.extantape.waycave.preview.GateDesign.OVERRIDE = gate((Map<?, ?>) gs.get(i % gs.size()));
                CavePlan plan;
                try { plan = CaveGen.generate(seed, p); }
                catch (RuntimeException e) {
                    fails.merge("did not build: " + e.getMessage(), 1, Integer::sum);
                    tsv.add(String.join("\t", p.id(), "" + seed, "no", "build failed", "", "", "", "", "", "", "", "", String.valueOf(e)));
                    continue;
                }
                built++;
                String c = ConceptCensus.checks(plan);
                Map<String, Integer> v = new LinkedHashMap<>();
                var m = NUM.matcher(c);
                while (m.find()) v.putIfAbsent(m.group(1), Integer.parseInt(m.group(2)));
                List<String> missing = new ArrayList<>();
                for (String t : List.of("spawn", "gate", "passage mouth", "welcome sign", "chamber two", "lookout", "map room"))
                    if (!plan.targets.containsKey(t)) missing.add(t);
                if (String.valueOf(plan.facts.get("signature")).startsWith("none")) missing.add("signature");
                boolean pass = missing.isEmpty() && v.getOrDefault("targetsMissedWalking", 1) == 0 && v.getOrDefault("hazards", 1) == 0
                    && v.getOrDefault("darkSpots", 1) == 0 && v.getOrDefault("zoneProblems", 1) == 0 && v.getOrDefault("drops", 1) == 0;
                if (pass) ok++;
                for (String t : missing) fails.merge("no " + t, 1, Integer::sum);
                for (var e : v.entrySet()) if (e.getValue() > 0) fails.merge(e.getKey() + " > 0", 1, Integer::sum);
                tsv.add(String.join("\t", p.id(), "" + seed, pass ? "yes" : "no", String.join(",", missing),
                    "" + v.get("targetsMissedWalking"), "" + v.get("hazards"), "" + v.get("darkSpots"), "" + v.get("zoneProblems"), "" + v.get("drops"),
                    String.valueOf(plan.facts.get("lookout at")), String.valueOf(plan.facts.get("map room")), String.valueOf(plan.facts), c));
                if (sl.size() < 3) {
                    PlanRender.Views vw = new PlanRender.Views(plan);
                    PlanRender.Cam lc = lookoutCam(plan, vw), mc = mapCam(plan, vw);
                    sl.add(new BufferedImage[] {copy(r.render(plan, vw.ledge(), false, false)), copy(r.render(plan, vw.gate(), false, false)),
                        lc == null ? null : copy(r.render(plan, lc, false, false)), mc == null ? null : copy(r.render(plan, mc, false, false)),
                        planView(plan, out, p.id() + "-seed-" + seed, p.label() + ", seed " + seed)});
                    ss.add(seed);
                }
                System.out.println(p.id() + " seed " + seed + (pass ? " pass" : " FAIL " + missing + " " + v));
            }
            summary.add(String.format("%s: %d seeds, %d built, %d passed every check. Failures: %s", p.label(), n, built, ok, fails.isEmpty() ? "none" : fails));
            shots.put(p.id(), sl);
            shotSeeds.put(p.id(), ss);
        }
        reset();
        java.nio.file.Files.write(new File(out, "seeds.tsv").toPath(), tsv);
        java.nio.file.Files.write(new File(out, "seeds-summary.txt").toPath(), summary);
        // One sheet per design: rows are the views, columns the three seeds.
        String[] rowNames = {"From the high ledge", "The gate", "From the Lookout", "The Map Room", "Plan"};
        for (var e : shots.entrySet()) {
            List<BufferedImage[]> l = e.getValue();
            int cw = 760, ch = cw * 666 / 1280, pad = 20, top = 120, lab = 44;
            int W = pad + 3 * (cw + pad);
            int planH = 0;
            for (BufferedImage[] b : l) planH = Math.max(planH, b[4].getHeight() * cw / b[4].getWidth());
            int H = top + 4 * (ch + lab) + planH + lab + pad;
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            PlanRender.fill(img, 0, 0, W, H, 0xFF17171C);
            File f = new File(out, e.getKey() + "-seeds.png");
            PlanRender.text(f, pad, 56, 40, true, "ffffff", "Waygrove round 6, " + LABELS.getOrDefault(e.getKey(), e.getKey()) + ": the same views on three seeds");
            PlanRender.text(f, pad, 96, 22, false, "c8c8c8", "Same rules, different layout: every seed has the gate, the loops, the Lookout and the Map Room.");
            for (int i = 0; i < l.size(); i++) {
                int x = pad + i * (cw + pad), y = top;
                PlanRender.text(f, x, y + 30, 22, true, "ffd27a", "Seed " + shotSeeds.get(e.getKey()).get(i));
                for (int row = 0; row < 5; row++) {
                    BufferedImage b = l.get(i)[row];
                    if (row > 0) PlanRender.text(f, x, y + 30, 20, false, "e6e6e6", rowNames[row]);
                    else PlanRender.text(f, x + 220, y + 30, 20, false, "e6e6e6", rowNames[row]);
                    if (b == null) { PlanRender.text(f, x, y + lab + 40, 20, false, "ff8080", "none fitted on this seed"); y += ch + lab; continue; }
                    int bh = row == 4 ? b.getHeight() * cw / b.getWidth() : ch;
                    PlanRender.scaleInto(img, x, y + lab, cw, bh, b, 0, 0, b.getWidth(), b.getHeight());
                    y += bh + lab;
                }
            }
            ImageIO.write(img, "png", f);
        }
        for (String line : summary) System.out.println(line);
    }

}
