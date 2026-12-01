package com.extantape.waycave.preview.tools;

import com.extantape.waycave.preview.Blocks;
import com.extantape.waycave.preview.CaveGen;
import com.extantape.waycave.preview.CavePlan;
import com.extantape.waycave.preview.Checks;
import com.extantape.waycave.preview.GateDesign;
import com.extantape.waycave.preview.Light;
import com.extantape.waycave.preview.Palette;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/**
 * Pictures of the preview cave made from its block plan, for review without the game. Not part of the plugin.
 *
 *   PlanRender <palettes.yml> <block texture folder> <output folder> [seed]
 *
 * The texture folder holds vanilla block textures (assets/minecraft/textures/block from a game client the owner has).
 * They are read at run time and never copied into the repo; the pictures that contain them stay outside it too.
 *
 * Simplified: stairs, walls and slabs are drawn as boxes, plants and dripstone as two crossed planes, lanterns as small
 * boxes; no particles, animation, clouds or entities; light is the plan's own block-light count, smoothed.
 */
public final class PlanRender {
    static final int W = 1280, H = 720, SS = 2;
    final File texDir;
    final Map<String, int[]> cache = new HashMap<>(); // name -> 16x16 ARGB (or null marker)

    PlanRender(File texDir) { this.texDir = texDir; }

    public static void main(String[] args) throws Exception {
        @SuppressWarnings("unchecked")
        Map<String, Object> root = new org.yaml.snakeyaml.Yaml().load(new FileInputStream(args[0]));
        List<String> problems = new ArrayList<>();
        Map<String, Palette> pals = Palette.readAll(root, problems);
        if (!problems.isEmpty()) throw new IllegalStateException(problems.toString());
        File out = new File(args[2]);
        out.mkdirs();
        long seed = args.length > 3 ? Long.parseLong(args[3]) : 20261129L;
        PlanRender r = new PlanRender(new File(args[1]));
        List<String[]> sheet = new ArrayList<>();
        Map<String, List<String[]>> rows = new LinkedHashMap<>();
        CavePlan first = null;
        for (Palette p : pals.values()) {
            CavePlan plan = CaveGen.generate(seed, p);
            if (first == null) first = plan;
            Views v = new Views(plan);
            String id = p.id(), name = p.label();
            List<String[]> row = new ArrayList<>();
            row.add(r.save(r.render(plan, v.ledge(), false, false), out, id + "-1-ledge", name + ": the cavern from a high ledge"));
            row.add(r.save(r.render(plan, v.floor(), false, false), out, id + "-2-floor", name + ": on the floor among the growth"));
            row.add(r.save(r.render(plan, v.passage(), false, false), out, id + "-3-passage", name + ": the hidden passage past the rockfall"));
            row.add(r.save(r.render(plan, v.deadEnd(), false, true), out, id + "-4-dead-end", name + ": the crevice as a player without access sees it"));
            BufferedImage cave = r.render(plan, v.gate(), false, false);
            CavePlan meadow = meadow(plan);
            BufferedImage world = r.render(meadow, new Views(meadow).gate(), true, false);
            String[] pair = r.save(sideBySide(cave, world), out, id + "-5-gate-pair", name + ": the gate pair, cave end and world end");
            text(new File(pair[0]), 20, 31, 18, true, "ffffff", "In the cave (" + name + ")");
            text(new File(pair[0]), W / 2 + 20, 31, 18, true, "ffffff", "In the world (a made-up meadow)");
            row.add(pair);
            row.add(r.save(r.render(plan, v.signature(), false, false), out, id + "-6-signature",
                name + ": its signature, the " + ("willow".equals(p.signature()) ? "glowing willow" : "ember maple")));
            rows.put(id, row);
        }
        // Side by side: each row one view, each column one palette.
        int n = rows.values().iterator().next().size();
        for (int k = 0; k < n; k++) for (List<String[]> row : rows.values()) sheet.add(row.get(k));
        OVERLAYS.add("columns\t" + rows.size());
        // Three worlds' gates, as each would stand in the cave: the same layers, different stone, crown and bands.
        r.gates(seed, out);
        for (String[] item : sheet) OVERLAYS.add(String.join("\t", "contact", new File(item[0]).getName(), item[1]));
        maps(first, out);
        r.swatches(pals, out);
        java.nio.file.Files.write(new File(out, "overlays.tsv").toPath(), OVERLAYS);
        System.out.println("Wrote renders to " + out);
    }

    /** Text and bars are written to overlays.tsv and drawn by scripts/preview-captions.swift: Java's font library
     *  isn't usable on every Mac, so this tool only ever touches pixels. */
    static final List<String> OVERLAYS = java.util.Collections.synchronizedList(new ArrayList<>());

    static void text(File f, int x, int y, int size, boolean bold, String hex, String s) {
        OVERLAYS.add(String.join("\t", "text", f.getName(), "" + x, "" + y, "" + size, bold ? "bold" : "plain", hex, s.replace('\t', ' ')));
    }

    String[] save(BufferedImage img, File dir, String name, String caption) throws Exception {
        File f = new File(dir, name + ".png");
        fill(img, 0, img.getHeight() - 54, img.getWidth(), 54, 0xAA000000);
        ImageIO.write(img, "png", f);
        text(f, 16, img.getHeight() - 30, 20, true, "ffffff", caption);
        text(f, 16, img.getHeight() - 10, 14, false, "dcdcdc", "Render from the block plan, not a game screenshot. Simplified shapes, no particles or animation.");
        System.out.println(f);
        return new String[] {f.getPath(), caption};
    }

    static void fill(BufferedImage img, int x0, int y0, int w, int h, int argb) {
        double a = ((argb >>> 24) & 255) / 255.0;
        for (int y = Math.max(0, y0); y < Math.min(img.getHeight(), y0 + h); y++) for (int x = Math.max(0, x0); x < Math.min(img.getWidth(), x0 + w); x++) {
            int o = img.getRGB(x, y);
            int r = (int) (((o >> 16) & 255) * (1 - a) + ((argb >> 16) & 255) * a), g = (int) (((o >> 8) & 255) * (1 - a) + ((argb >> 8) & 255) * a), b = (int) ((o & 255) * (1 - a) + (argb & 255) * a);
            img.setRGB(x, y, (r << 16) | (g << 8) | b);
        }
    }

    /** Copies a region of src into a region of dst, averaging the source pixels under each target pixel. */
    static void scaleInto(BufferedImage dst, int dx, int dy, int dw, int dh, BufferedImage src, int sx, int sy, int sw, int sh) {
        for (int y = 0; y < dh; y++) for (int x = 0; x < dw; x++) {
            int x0 = sx + x * sw / dw, x1 = Math.max(x0 + 1, sx + (x + 1) * sw / dw), y0 = sy + y * sh / dh, y1 = Math.max(y0 + 1, sy + (y + 1) * sh / dh);
            long r = 0, g = 0, b = 0, n = 0;
            for (int yy = y0; yy < y1; yy++) for (int xx = x0; xx < x1; xx++) { int c = src.getRGB(xx, yy); r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; n++; }
            dst.setRGB(dx + x, dy + y, (int) ((r / n) << 16 | (g / n) << 8 | (b / n)));
        }
    }

    static void disc(BufferedImage img, int cx, int cy, int r, int rgb) {
        for (int y = -r; y <= r; y++) for (int x = -r; x <= r; x++)
            if (x * x + y * y <= r * r && cx + x >= 0 && cy + y >= 0 && cx + x < img.getWidth() && cy + y < img.getHeight()) img.setRGB(cx + x, cy + y, rgb);
    }

    // ------------------------------------------------------------------------------------------------------------
    // Views

    record Cam(double x, double y, double z, double yaw, double pitch, double fov) {}

    static final class Views {
        final CavePlan p;
        Views(CavePlan p) { this.p = p; }

        Cam look(double x, double y, double z, double tx, double ty, double tz, double fov) {
            double dx = tx - x, dy = ty - y, dz = tz - z;
            return new Cam(x, y, z, Math.atan2(dx, dz), Math.atan2(dy, Math.hypot(dx, dz)), fov);
        }

        Cam ledge() {
            String[] at = String.valueOf(p.facts.get("landmark at")).split(",");
            double lx = Double.parseDouble(at[0]) + 0.5, lz = Double.parseDouble(at[1]) + 0.5;
            Checks.Result r = Checks.reach(Checks.of(p), p.spawn, false, 1, p.h - 2);
            Checks.Stand best = null;
            int peak0 = ((Number) p.facts.getOrDefault("peak above lowest floor", 40)).intValue();
            if (com.extantape.waycave.preview.Garden.ON) {
                // With a garden the highest stand is often a planted bank: pick a high spot with an open view instead.
                // Round 8: aim a little down at the signature tree's middle from a stand well above its base, so the
                // picture shows the floor, the tree and the far wall the way a player arriving up high sees them.
                String[] sc = String.valueOf(p.facts.getOrDefault("signature center", "")).split(",");
                double base = sc.length == 3 ? Double.parseDouble(sc[1]) : -1;
                double bestScore = -1e9, bestTy = 0;
                for (Checks.Stand s : r.reached().values()) {
                    double d = Math.hypot(s.x() - lx, s.z() - lz);
                    if (d < 18 || d > 40 || s.x() >= p.protectedFromX - 8) continue;
                    double ty = base >= 0 ? base + 7 : s.sh() + peak0 * 0.2;
                    double ex = s.x() + 0.5, ey = s.sh() + 1.62, ez = s.z() + 0.5;
                    double score = (base >= 0 ? Math.min(14, s.sh() - base) * 2.0 : s.sh() * 0.5) + airLine(ex, ey, ez, lx, ty, lz) * 40
                        + roomAround(ex, ey, ez) * 30 + viewOpen(ex, ey, ez, lx, ty, lz) * 90;
                    if (score > bestScore) { bestScore = score; best = s; bestTy = ty; }
                }
                if (best != null) return look(best.x() + 0.5, best.sh() + 1.62, best.z() + 0.5, lx, bestTy, lz, 78);
            }
            for (Checks.Stand s : r.reached().values()) {
                double d = Math.hypot(s.x() - lx, s.z() - lz);
                if (d < 18 || d > 34 || s.x() >= p.protectedFromX - 8) continue;
                if (best == null || s.sh() > best.sh() || (s.sh() == best.sh() && d > Math.hypot(best.x() - lx, best.z() - lz))) best = s;
            }
            if (best == null) best = new Checks.Stand(p.spawn[0], p.spawn[2], p.spawn[1]);
            int peak = ((Number) p.facts.getOrDefault("peak above lowest floor", 40)).intValue();
            return look(best.x() + 0.5, best.sh() + 1.62, best.z() + 0.5, lx, best.sh() + peak * 0.45, lz, 78);
        }

        Cam gate() {
            int[] g = p.gate;
            return look(g[0] + 2.2, g[1] + 1.62, g[2] + 9.5, g[0] + 0.5, g[1] + 4.2, g[2] + 0.5, 70);
        }

        Cam signature() {
            String[] c = String.valueOf(p.facts.getOrDefault("signature center", p.facts.get("landmark at") + ",30")).split(",");
            double sx = Double.parseDouble(c[0]) + 0.5, sy = Double.parseDouble(c[1]), sz = Double.parseDouble(c[2]) + 0.5;
            Checks.Result r = Checks.reach(Checks.of(p), p.spawn, false, 1, p.h - 2);
            Checks.Stand best = null;
            double bestScore = -1e9;
            for (Checks.Stand s : r.reached().values()) {
                double d = Math.hypot(s.x() - sx, s.z() - sz);
                if (d < 15 || d > 30 || s.x() >= p.protectedFromX - 8) continue;
                // round 8: also reward room around the eye and a clear near field, so the view isn't taken from under a lip or overhang.
                double ex = s.x() + 0.5, ey = s.sh() + 1.62, ez = s.z() + 0.5;
                double score = s.sh() * 0.4 - Math.abs(d - 21) + clearLine(ex, ey, ez, sx, sy, sz) * 30 + clearLine(ex, ey, ez, sx, sy + 8, sz) * 20
                    + roomAround(ex, ey, ez) * 40;
                if (score > bestScore) { bestScore = score; best = s; }
            }
            if (best == null) best = new Checks.Stand(p.spawn[0], p.spawn[2], p.spawn[1]);
            return look(best.x() + 0.5, best.sh() + 1.62, best.z() + 0.5, sx, sy + 2, sz, 80);
        }

        /** Share of the near half of a sight line that is plain air (plants count as blocking the view). */
        double airLine(double x0, double y0, double z0, double x1, double y1, double z1) {
            int steps = 40, open = 0;
            for (int i = 1; i <= steps; i++) {
                double t = i / (double) steps * 0.5;
                String b = p.get((int) Math.floor(x0 + (x1 - x0) * t), (int) Math.floor(y0 + (y1 - y0) * t), (int) Math.floor(z0 + (z1 - z0) * t));
                if (b.equals(Blocks.AIR) || Blocks.name(b).equals("light")) open++;
            }
            return open / (double) steps;
        }

        /** Share of short rays from the eye (sideways and up) that stay in open space for 5 blocks. */
        double roomAround(double x, double y, double z) {
            int open = 0, n = 0;
            for (int k = 0; k < 12; k++) {
                double ang = k * Math.PI / 6, up = k % 3 == 0 ? 0.8 : 0.15;
                for (int i = 1; i <= 5; i++, n++)
                    if (Blocks.passable(p.get((int) Math.floor(x + Math.sin(ang) * i), (int) Math.floor(y + up * i), (int) Math.floor(z + Math.cos(ang) * i)))) open++;
            }
            return open / (double) n;
        }

        /** Share of rays across a 78-degree frame that stay in open space for their first 8 blocks. */
        double viewOpen(double x, double y, double z, double tx, double ty, double tz) {
            double yaw = Math.atan2(tx - x, tz - z), pitch = Math.atan2(ty - y, Math.hypot(tx - x, tz - z));
            int open = 0, n = 0;
            for (int a = -3; a <= 3; a++) for (int b = -2; b <= 2; b++) {
                double ya = yaw + a * 0.2, pi = pitch + b * 0.17;
                double dx = Math.sin(ya) * Math.cos(pi), dy = Math.sin(pi), dz = Math.cos(ya) * Math.cos(pi);
                for (int i = 1; i <= 8; i++, n++) if (Blocks.passable(p.get((int) Math.floor(x + dx * i), (int) Math.floor(y + dy * i), (int) Math.floor(z + dz * i)))) open++;
            }
            return open / (double) n;
        }

        /** Share of a sight line that passes through open space. */
        double clearLine(double x0, double y0, double z0, double x1, double y1, double z1) {
            int steps = 40, open = 0;
            for (int i = 1; i <= steps; i++) {
                double t = i / (double) steps * 0.7;
                String b = p.get((int) Math.floor(x0 + (x1 - x0) * t), (int) Math.floor(y0 + (y1 - y0) * t), (int) Math.floor(z0 + (z1 - z0) * t));
                if (Blocks.passable(b)) open++;
            }
            return open / (double) steps;
        }

        Cam floor() {
            String[] c0 = String.valueOf(p.facts.getOrDefault("signature center", p.facts.get("landmark at") + ",20")).split(",");
            double tx0 = Double.parseDouble(c0[0]) + 0.5, tz0 = Double.parseDouble(c0[2]) + 0.5;
            Checks.Result r = Checks.reach(Checks.of(p), p.spawn, false, 1, p.h - 2);
            Checks.Stand best = null;
            double bestScore = -1;
            for (Checks.Stand s : r.reached().values()) {
                if (s.x() >= p.protectedFromX - 8 || (s.x() + s.z()) % 3 != 0) continue;
                // With a garden, stand where a player walks: on the path, looking over the planting.
                if (com.extantape.waycave.preview.Garden.ON) {
                    String under = Blocks.name(p.get(s.x(), s.fy(), s.z())), below = Blocks.name(p.get(s.x(), s.fy() - 1, s.z()));
                    java.util.Set<String> paved = new java.util.HashSet<>(java.util.List.of("sandstone", "smooth_sandstone"));
                    paved.add(com.extantape.waycave.preview.Garden.PATH); paved.add(com.extantape.waycave.preview.Garden.SLAB);
                    paved.add("sandstone_slab"); paved.add("smooth_sandstone_slab");
                    if (!paved.contains(under) && !paved.contains(below)) continue;
                }
                // Out in the open, with a clear view toward the cavern's middle. Round 8: lamp posts are fences now and
                // block a cell, so allow a few blocked cells rather than demanding a perfectly empty square.
                int blocked = 0;
                for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
                    if (!Blocks.passable(p.get(s.x() + dx, s.fy() + 2, s.z() + dz))) blocked++;
                if (blocked > 3) continue;
                // Round 8: wall-light clusters made corners of the paved spawn room score highest. Ask for a clear sight
                // line toward the signature and count only growth, so the view stands among plants looking into the cave.
                double ex = s.x() + 0.5, ey = s.sh() + 1.62, ez = s.z() + 0.5;
                if (clearLine(ex, ey, ez, tx0, s.sh() + 4.5, tz0) < 0.8 || roomAround(ex, ey, ez) < 0.6) continue;
                int plants = 0;
                for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int dy = -1; dy <= 8; dy++) {
                    String b = p.get(s.x() + dx, s.fy() + dy, s.z() + dz);
                    if (Blocks.passable(b) && !b.equals(Blocks.AIR) && !Blocks.name(b).equals("light")) plants++;
                }
                if (plants > bestScore) { bestScore = plants; best = s; }
            }
            if (best == null) best = new Checks.Stand(p.spawn[0], p.spawn[2], p.spawn[1]);
            String[] c = String.valueOf(p.facts.getOrDefault("signature center", p.facts.get("landmark at") + ",20")).split(",");
            double tx = Double.parseDouble(c[0]) + 0.5, tz = Double.parseDouble(c[2]) + 0.5;
            return look(best.x() + 0.5, best.sh() + 1.62, best.z() + 0.5, tx, best.sh() + 4.5, tz, 82);
        }

        Cam passage() {
            int[] n = p.niche.get(0);
            double y = p.targets.get("passage mouth")[1] + 1.62;
            return look(p.protectedFromX + 2.5, y, n[1] + 1.0, p.protectedFromX + 9.5, y - 0.3, n[1] - 5.0, 75);
        }

        Cam deadEnd() {
            int[] n = p.niche.get(0);
            double y = p.targets.get("passage mouth")[1] + 1.62;
            int bx = p.protectedFromX - 4;
            // From the shared bend, looking straight into the crevice: two blocks of niche, then the fallen rock.
            return look(bx - 0.7, y, n[1] + 1.0, bx + 5.0, y - 0.5, n[1] + 1.0, 74);
        }
    }

    /** A made-up meadow with the world end of the gate, built from the same signature as the cave end. */
    static CavePlan meadow(CavePlan cave) {
        CavePlan m = new CavePlan(40, 30, 40, cave.seed, "meadow");
        for (int x = 0; x < 40; x++) for (int z = 0; z < 40; z++) {
            for (int y = 0; y < 4; y++) m.set(x, y, z, "minecraft:dirt");
            m.set(x, 4, z, "minecraft:grass_block");
            for (int y = 5; y < 30; y++) m.set(x, y, z, Blocks.AIR);
        }
        GateDesign.Blueprint bp = GateDesign.build(GateDesign.deal(cave.seed, List.of("meadow")).get("meadow"));
        for (GateDesign.Part p : bp.parts()) m.set(20 + p.a(), 5 + p.v(), 15 + p.d(), p.data());
        m.gate = new int[] {20, 5, 15};
        m.spawn = new int[] {20, 5, 20};
        return m;
    }

    /** The gates three worlds would get in this cave, in a row on a made-up meadow in daylight. */
    void gates(long seed, File out) throws Exception {
        List<String> worlds = List.of("meadow", "dunes", "tundra");
        Map<String, GateDesign.Signature> sig = GateDesign.deal(seed, worlds);
        CavePlan m = new CavePlan(60, 30, 40, seed, "gates");
        for (int x = 0; x < 60; x++) for (int z = 0; z < 40; z++) {
            for (int y = 0; y < 4; y++) m.set(x, y, z, "minecraft:dirt");
            m.set(x, 4, z, "minecraft:grass_block");
            for (int y = 5; y < 30; y++) m.set(x, y, z, Blocks.AIR);
        }
        int i = 0;
        for (String w : worlds) {
            GateDesign.Blueprint bp = GateDesign.build(sig.get(w));
            for (GateDesign.Part p : bp.parts()) m.set(44 - i * 14 + p.a(), 5 + p.v(), 15 + p.d(), p.data()); // the camera looks north, so the first is on the left
            i++;
        }
        m.gate = new int[] {30, 5, 15};
        m.spawn = new int[] {30, 5, 30};
        Cam c = new Views(m).look(30.5, 9.5, 36.5, 30.5, 8.5, 15.5, 62);
        String[] saved = save(render(m, c, true, false), out, "gates-three-worlds", "Three worlds' gates: same layers, each its own stone, crown and bands");
        int k = 0;
        for (String w : worlds) {
            GateDesign.Signature g = sig.get(w);
            text(new File(saved[0]), 70 + k * 400, 40, 16, true, "ffffff", w + ": " + g.shape().replace("-", ", ") + ", " + g.main().replace('_', ' '));
            k++;
        }
    }

    /** The middle halves of two views side by side. Their titles are added with the caption. */
    static BufferedImage sideBySide(BufferedImage a, BufferedImage b) {
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        scaleInto(out, 0, 0, W / 2, H, a, W / 4, 0, W / 2, H);
        scaleInto(out, W / 2, 0, W / 2, H, b, W / 4, 0, W / 2, H);
        fill(out, W / 2 - 2, 0, 4, H, 0xFF000000);
        fill(out, 10, 10, 300, 30, 0x96000000);
        fill(out, W / 2 + 10, 10, 340, 30, 0x96000000);
        return out;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Ray casting

    BufferedImage render(CavePlan p, Cam c, boolean daylight, boolean rockfall) {
        Checks.Grid grid = rockfall ? Checks.withRockfall(p) : Checks.of(p);
        Light light = Light.of(p);
        int w = W * SS, h = H * SS;
        float[] rgb = new float[w * h * 3], glow = new float[w * h * 3];
        double cy = Math.cos(c.yaw()), sy = Math.sin(c.yaw()), cp = Math.cos(c.pitch()), sp = Math.sin(c.pitch());
        double fx = sy * cp, fyv = sp, fz = cy * cp; // forward
        double rx = cy, rz = -sy;                    // right (y = 0)
        double ux = -sy * sp, uy = cp, uz = -cy * sp; // up
        double tan = Math.tan(Math.toRadians(c.fov()) / 2), aspect = w / (double) h;
        IntStream.range(0, h).parallel().forEach(py -> {
            for (int px = 0; px < w; px++) {
                double sx = (2 * (px + 0.5) / w - 1) * tan * aspect, syy = (1 - 2 * (py + 0.5) / h) * tan;
                double dx = fx + rx * sx + ux * syy, dy = fyv + uy * syy, dz = fz + rz * sx + uz * syy;
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                float[] col = trace(p, grid, light, c.x(), c.y(), c.z(), dx / len, dy / len, dz / len, daylight);
                int i = (py * w + px) * 3;
                rgb[i] = col[0]; rgb[i + 1] = col[1]; rgb[i + 2] = col[2];
                glow[i] = col[3]; glow[i + 1] = col[4]; glow[i + 2] = col[5];
            }
        });
        sprites(p, c, glow, w, h, fx, fyv, fz, rx, rz, ux, uy, uz, tan, aspect, daylight);
        bloom(glow, w, h);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            double r = 0, g = 0, b = 0;
            for (int j = 0; j < SS; j++) for (int k = 0; k < SS; k++) {
                int i = ((y * SS + j) * w + x * SS + k) * 3;
                r += rgb[i] + glow[i]; g += rgb[i + 1] + glow[i + 1]; b += rgb[i + 2] + glow[i + 2];
            }
            int n = SS * SS;
            img.setRGB(x, y, (tone(r / n) << 16) | (tone(g / n) << 8) | tone(b / n));
        }
        return img;
    }

    static int tone(double v) {
        double t = v / (1 + v * 0.25); // gentle shoulder
        return (int) Math.max(0, Math.min(255, Math.round(Math.pow(Math.max(0, t), 1 / 2.2) * 255)));
    }

    float[] trace(CavePlan p, Checks.Grid grid, Light light, double ox, double oy, double oz, double dx, double dy, double dz, boolean day) {
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int stx = dx > 0 ? 1 : -1, sty = dy > 0 ? 1 : -1, stz = dz > 0 ? 1 : -1;
        double tdx = Math.abs(1 / dx), tdy = Math.abs(1 / dy), tdz = Math.abs(1 / dz);
        double tmx = (dx > 0 ? (x + 1 - ox) : (ox - x)) * tdx, tmy = (dy > 0 ? (y + 1 - oy) : (oy - y)) * tdy, tmz = (dz > 0 ? (z + 1 - oz) : (oz - z)) * tdz;
        double t = 0, trans = 1;
        float r = 0, g = 0, b = 0, gr = 0, gg = 0, gb = 0;
        float[] fog = day ? new float[] {0.55f, 0.72f, 0.95f} : new float[] {0.012f, 0.014f, 0.022f};
        for (int step = 0; step < 600 && t < 170; step++) {
            double tNext = Math.min(tmx, Math.min(tmy, tmz));
            if (!p.in(x, y, z)) {
                if (day) break;
            } else {
                String data = grid.get(x, y, z);
                if (!data.equals(Blocks.AIR) && !Blocks.name(data).equals("light")) {
                    Hit hit = intersect(data, x, y, z, ox, oy, oz, dx, dy, dz, t, tNext);
                    if (hit != null) {
                        float[] tc = texel(data, hit);
                        if (tc != null && tc[3] > 0.5f) {
                            boolean emissive = Blocks.glow(data) > 0;
                            double bright;
                            if (day) bright = shade(hit.face) * 1.05;
                            else {
                                double l = smoothLight(p, grid, light, hit, ox + dx * hit.t, oy + dy * hit.t, oz + dz * hit.t);
                                double b0 = l / 15.0;
                                bright = Math.max(0.02, b0 / (4 - 3 * b0)) * 1.6 * shade(hit.face);
                            }
                            if (emissive) bright = Math.max(bright, 1.15);
                            float fogT = (float) clamp((hit.t - (day ? 60 : 24)) / (day ? 160 : 120), 0, 1);
                            boolean water = Blocks.water(data) && Blocks.name(data).equals("water");
                            float a = water ? 0.55f : 1f;
                            float wr = (float) (day ? 1 : 1.0), wg = (float) (day ? 1 : 0.93), wb = (float) (day ? 1 : 0.82);
                            float cr = (float) (tc[0] * bright * wr), cg = (float) (tc[1] * bright * wg), cb = (float) (tc[2] * bright * wb);
                            cr = cr * (1 - fogT) + fog[0] * fogT; cg = cg * (1 - fogT) + fog[1] * fogT; cb = cb * (1 - fogT) + fog[2] * fogT;
                            r += trans * a * cr; g += trans * a * cg; b += trans * a * cb;
                            if (emissive && !water) {
                                float k = (float) (0.9 * (1 - fogT) * Blocks.glow(data) / 15.0);
                                gr += trans * tc[0] * k; gg += trans * tc[1] * k; gb += trans * tc[2] * k;
                            }
                            trans *= (1 - a);
                            if (trans < 0.02) return new float[] {r, g, b, gr, gg, gb};
                        }
                    }
                }
            }
            t = tNext;
            if (tmx == tNext) { x += stx; tmx += tdx; } else if (tmy == tNext) { y += sty; tmy += tdy; } else { z += stz; tmz += tdz; }
        }
        if (day && dy > 0) { float k = (float) clamp(dy * 1.5, 0, 1); fog = new float[] {0.55f - 0.2f * k, 0.72f - 0.1f * k, 0.95f}; }
        return new float[] {(float) (r + trans * fog[0]), (float) (g + trans * fog[1]), (float) (b + trans * fog[2]), gr, gg, gb};
    }

    static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }

    static double shade(int face) { return switch (face) { case 0 -> 1.0; case 1 -> 0.5; case 2, 3 -> 0.8; default -> 0.62; }; }

    /** Light at a surface: the open cells just in front of it, blended over a 2x2x2 neighbourhood. */
    static double smoothLight(CavePlan p, Checks.Grid g, Light l, Hit hit, double hx, double hy, double hz) {
        double[] n = NORMALS[hit.face];
        double sx = hx + n[0] * 0.5 - 0.5, sy = hy + n[1] * 0.5 - 0.5, sz = hz + n[2] * 0.5 - 0.5;
        int x0 = (int) Math.floor(sx), y0 = (int) Math.floor(sy), z0 = (int) Math.floor(sz);
        double fx = sx - x0, fy = sy - y0, fz = sz - z0, sum = 0, wsum = 0;
        for (int i = 0; i < 8; i++) {
            int x = x0 + (i & 1), y = y0 + ((i >> 1) & 1), z = z0 + ((i >> 2) & 1);
            double w = ((i & 1) == 1 ? fx : 1 - fx) * (((i >> 1) & 1) == 1 ? fy : 1 - fy) * (((i >> 2) & 1) == 1 ? fz : 1 - fz);
            if (!Blocks.seeThrough(g.get(x, y, z))) continue;
            sum += w * l.get(x, y, z); wsum += w;
        }
        if (wsum < 1e-6) {
            int x = (int) Math.floor(hx + n[0] * 0.5), y = (int) Math.floor(hy + n[1] * 0.5), z = (int) Math.floor(hz + n[2] * 0.5);
            return l.get(x, y, z);
        }
        return sum / wsum;
    }

    static final double[][] NORMALS = {{0, 1, 0}, {0, -1, 0}, {0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}};

    record Hit(double t, int face, double u, double v) {}

    /** Faces: 0 top, 1 bottom, 2 north (-z), 3 south (+z), 4 east (+x), 5 west (-x). */
    Hit intersect(String data, int x, int y, int z, double ox, double oy, double oz, double dx, double dy, double dz, double t0, double t1) {
        String n = Blocks.name(data);
        List<double[]> boxes = new ArrayList<>();
        if (cross(n)) return crossHit(data, x, y, z, ox, oy, oz, dx, dy, dz, t0, t1);
        if (n.equals("glow_lichen")) return lichenHit(data, x, y, z, ox, oy, oz, dx, dy, dz, t0, t1);
        if (n.endsWith("_slab")) boxes.add(data.contains("type=top") ? new double[] {0, .5, 0, 1, 1, 1} : data.contains("type=double") ? new double[] {0, 0, 0, 1, 1, 1} : new double[] {0, 0, 0, 1, .5, 1});
        else if (n.endsWith("_wall")) {
            boxes.add(new double[] {.25, 0, .25, .75, 1, .75});
            if (data.contains("north=low")) boxes.add(new double[] {.3125, 0, 0, .6875, .875, .5});
            if (data.contains("south=low")) boxes.add(new double[] {.3125, 0, .5, .6875, .875, 1});
            if (data.contains("east=low")) boxes.add(new double[] {.5, 0, .3125, 1, .875, .6875});
            if (data.contains("west=low")) boxes.add(new double[] {0, 0, .3125, .5, .875, .6875});
        } else if (n.endsWith("_stairs")) {
            boolean top = data.contains("half=top");
            boxes.add(top ? new double[] {0, .5, 0, 1, 1, 1} : new double[] {0, 0, 0, 1, .5, 1});
            double y0 = top ? 0 : .5, y1 = top ? .5 : 1;
            if (data.contains("facing=north")) boxes.add(new double[] {0, y0, 0, 1, y1, .5});
            else if (data.contains("facing=south")) boxes.add(new double[] {0, y0, .5, 1, y1, 1});
            else if (data.contains("facing=east")) boxes.add(new double[] {.5, y0, 0, 1, y1, 1});
            else boxes.add(new double[] {0, y0, 0, .5, y1, 1});
        } else if (n.endsWith("_fence")) boxes.add(new double[] {.375, 0, .375, .625, 1, .625});
        else if (n.endsWith("lantern")) boxes.add(data.contains("hanging=true") ? new double[] {.3125, .0625, .3125, .6875, .5625, .6875} : new double[] {.3125, 0, .3125, .6875, .5, .6875});
        else if (n.equals("water")) boxes.add(new double[] {0, 0, 0, 1, .875, 1});
        else if (n.endsWith("_carpet") || n.equals("leaf_litter") || n.equals("pink_petals") || n.equals("wildflowers") || n.equals("lily_pad")) boxes.add(new double[] {0, 0, 0, 1, .0625, 1});
        else boxes.add(new double[] {0, 0, 0, 1, 1, 1});
        Hit best = null;
        for (double[] bx : boxes) {
            Hit h = box(bx, x, y, z, ox, oy, oz, dx, dy, dz);
            if (h != null && h.t >= t0 - 1e-6 && h.t <= t1 + 1e-6 && (best == null || h.t < best.t)) best = h;
        }
        return best;
    }

    static Hit box(double[] b, int x, int y, int z, double ox, double oy, double oz, double dx, double dy, double dz) {
        double[] lo = {x + b[0], y + b[1], z + b[2]}, hi = {x + b[3], y + b[4], z + b[5]};
        double[] o = {ox, oy, oz}, d = {dx, dy, dz};
        double tn = -1e9, tf = 1e9;
        int axis = -1; boolean neg = false;
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) { if (o[a] < lo[a] || o[a] > hi[a]) return null; continue; }
            double ta = (lo[a] - o[a]) / d[a], tb = (hi[a] - o[a]) / d[a];
            boolean n = ta < tb;
            double near = Math.min(ta, tb), far = Math.max(ta, tb);
            if (near > tn) { tn = near; axis = a; neg = n; }
            tf = Math.min(tf, far);
        }
        if (tn > tf || tf < 0 || axis < 0) return null;
        double hx = ox + dx * tn - x, hy = oy + dy * tn - y, hz = oz + dz * tn - z;
        int face; double u, v;
        if (axis == 1) { face = neg ? 1 : 0; u = hx; v = hz; }
        else if (axis == 2) { face = neg ? 2 : 3; u = hx; v = 1 - hy; }
        else { face = neg ? 5 : 4; u = hz; v = 1 - hy; }
        return new Hit(tn, face, frac(u), clamp(v, 0, 0.9999));
    }

    static double frac(double v) { return v - Math.floor(v); }

    static boolean cross(String n) {
        return n.equals("pale_hanging_moss") || n.equals("fern") || n.equals("short_grass") || n.equals("firefly_bush")
            || n.equals("crimson_roots") || n.equals("red_mushroom") || n.equals("brown_mushroom") || n.equals("open_eyeblossom")
            || n.equals("large_fern") || n.equals("tall_grass") || n.equals("rose_bush") || n.equals("peony") || n.equals("bush")
            || n.equals("torchflower") || n.equals("poppy") || n.equals("orange_tulip") || n.equals("red_tulip") || n.equals("crimson_fungus") || n.equals("short_dry_grass")
            || n.equals("small_dripleaf") || n.startsWith("cave_vines") || n.startsWith("weeping_vines") || n.equals("hanging_roots") || n.equals("pointed_dripstone")
            || n.equals("sea_pickle") || n.equals("amethyst_cluster") || n.equals("iron_chain") || n.equals("end_rod") || n.equals("spore_blossom")
            // Scratch (round 5)
            || n.equals("warped_roots") || n.equals("nether_sprouts") || n.equals("warped_fungus") || n.equals("blue_orchid") || n.equals("cornflower")
            || n.equals("allium") || n.equals("azure_bluet") || n.equals("oxeye_daisy") || n.equals("dandelion") || n.equals("lily_of_the_valley")
            || n.equals("lilac") || n.equals("pitcher_plant") || n.equals("dead_bush") || n.equals("tall_dry_grass");
    }

    static Hit crossHit(String data, int x, int y, int z, double ox, double oy, double oz, double dx, double dy, double dz, double t0, double t1) {
        Hit best = null;
        // Two vertical planes through the cell's diagonals.
        for (int k = 0; k < 2; k++) {
            double nx = k == 0 ? 1 : 1, nz = k == 0 ? -1 : 1, c = k == 0 ? (x - z) : (x + z + 1);
            double denom = nx * dx + nz * dz;
            if (Math.abs(denom) < 1e-9) continue;
            double t = (c - nx * ox - nz * oz) / denom;
            if (t < t0 - 1e-6 || t > t1 + 1e-6) continue;
            double hx = ox + dx * t - x, hy = oy + dy * t - y, hz = oz + dz * t - z;
            if (hx < 0 || hx > 1 || hz < 0 || hz > 1 || hy < 0 || hy > 1) continue;
            Hit h = new Hit(t, 2, k == 0 ? hx : hz, clamp(1 - hy, 0, 0.9999));
            if (best == null || t < best.t) best = h;
        }
        return best;
    }

    static Hit lichenHit(String data, int x, int y, int z, double ox, double oy, double oz, double dx, double dy, double dz, double t0, double t1) {
        Hit best = null;
        double[][] planes = {{2, 0.02, 0}, {2, 0.98, 1}, {0, 0.98, 2}, {0, 0.02, 3}};
        String[] keys = {"west=true", "east=true", "south=true", "north=true"};
        int[] axes = {0, 0, 2, 2};
        double[] at = {0.02, 0.98, 0.98, 0.02};
        for (int k = 0; k < 4; k++) {
            if (!data.contains(keys[k])) continue;
            int a = axes[k];
            double o = a == 0 ? ox : oz, d = a == 0 ? dx : dz, base = a == 0 ? x : z;
            if (Math.abs(d) < 1e-9) continue;
            double t = (base + at[k] - o) / d;
            if (t < t0 - 1e-6 || t > t1 + 1e-6) continue;
            double hx = ox + dx * t - x, hy = oy + dy * t - y, hz = oz + dz * t - z;
            if (hy < 0 || hy > 1 || (a == 0 ? (hz < 0 || hz > 1) : (hx < 0 || hx > 1))) continue;
            Hit h = new Hit(t, a == 0 ? 4 : 2, a == 0 ? hz : hx, clamp(1 - hy, 0, 0.9999));
            if (best == null || t < best.t) best = h;
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Textures

    float[] texel(String data, Hit h) {
        String name = texture(data, h.face);
        int[] px = load(name);
        if (px == null) return new float[] {0.5f, 0.5f, 0.5f, 1};
        int u = (int) (h.u * 16) & 15, v = (int) (h.v * 16) & 15;
        int argb = px[v * 16 + u];
        float a = ((argb >>> 24) & 255) / 255f;
        float r = lin((argb >> 16) & 255), g = lin((argb >> 8) & 255), b = lin(argb & 255);
        String n = Blocks.name(data);
        if (n.equals("grass_block") && h.face == 0) { r *= 0.47f; g *= 0.75f; b *= 0.33f; }
        if (n.equals("water")) { r = r * 0.25f; g = g * 0.45f; b = b * 0.9f; a = 1; }
        if (grassTint(n)) { r *= 0.47f; g *= 0.75f; b *= 0.33f; }
        if (n.equals("leaf_litter")) { r *= 0.78f; g *= 0.5f; b *= 0.26f; }
        // Scratch (round 5): leaves the game tints. Mangrove has a fixed tint; jungle and oak follow the biome (plains foliage here).
        if (n.equals("mangrove_leaves")) { r *= 0.55f; g *= 0.69f; b *= 0.15f; }
        if (n.equals("jungle_leaves") || n.equals("oak_leaves")) { r *= 0.47f; g *= 0.67f; b *= 0.18f; }
        if (n.equals("lily_pad")) { r *= 0.13f; g *= 0.5f; b *= 0.19f; }
        return new float[] {r, g, b, a};
    }

    /** Plants the game tints with the biome's grass color (the preview uses one fixed tint). */
    static boolean grassTint(String n) {
        return n.equals("fern") || n.equals("short_grass") || n.equals("large_fern") || n.equals("tall_grass") || n.equals("bush");
    }

    static float lin(int c) { return (float) Math.pow(c / 255.0, 2.2); }

    String texture(String data, int face) {
        String n = Blocks.name(data);
        if (n.startsWith("cave_vines")) return (n.equals("cave_vines") ? "cave_vines" : "cave_vines_plant") + (data.contains("berries=true") ? "_lit" : "");
        if (n.equals("pointed_dripstone")) {
            String th = data.replaceAll(".*thickness=([a-z_]+).*", "$1");
            return "pointed_dripstone_down_" + th;
        }
        if (n.equals("water")) return "water_still";
        if (n.endsWith("_fence")) return n.replace("_fence", "_planks");
        if (n.equals("pitcher_plant")) return data.contains("half=upper") ? "pitcher_crop_top_stage_4" : "pitcher_crop_bottom_stage_4";
        if (n.equals("large_fern") || n.equals("tall_grass") || n.equals("rose_bush") || n.equals("peony") || n.equals("lilac"))
            return n + (data.contains("half=upper") ? "_top" : "_bottom");
        if (n.equals("pale_hanging_moss")) return data.contains("tip=true") ? "pale_hanging_moss_tip" : "pale_hanging_moss";
        if (n.equals("moss_carpet")) return "moss_block";
        if (n.equals("small_dripleaf")) return data.contains("half=upper") ? "small_dripleaf_top" : "small_dripleaf_stem_bottom";
        if (n.equals("azalea") || n.equals("flowering_azalea")) return face == 0 ? n + "_top" : n + "_side";
        if (n.endsWith("_wood")) return n.replace("_wood", "_log");
        if (n.endsWith("_hyphae")) return n.replace("_hyphae", "_stem");
        if (n.equals("grass_block")) return face == 0 ? "grass_block_top" : face == 1 ? "dirt" : "grass_block_side";
        String base = n.replaceAll("_(wall|stairs|slab)$", "");
        if (!base.equals(n) && base.endsWith("_brick")) base = base + "s";
        if (base.equals("smooth_sandstone")) return "sandstone_top";
        if (base.equals("smooth_red_sandstone")) return "red_sandstone_top";
        if (base.equals("quartz_block")) return face <= 1 ? "quartz_block_top" : "quartz_block_side";
        String[] tries = face <= 1 ? new String[] {base + "_top", base, base + "_side"} : new String[] {base + "_side", base, base + "_top"};
        if (base.endsWith("_nylium") && face > 1) tries = new String[] {base + "_side", base};
        if ((base.equals("mycelium") || base.equals("podzol")) && face > 1) tries = new String[] {base + "_side"};
        if (face == 1 && (base.endsWith("_nylium") || base.equals("mycelium") || base.equals("podzol"))) return "dirt";
        if (base.equals("deepslate") && face > 1) tries = new String[] {"deepslate"};
        for (String t : tries) if (load(t) != null) return t;
        return base;
    }

    synchronized int[] load(String name) {
        if (cache.containsKey(name)) return cache.get(name);
        int[] px = null;
        File f = new File(texDir, name + ".png");
        if (f.isFile()) try {
            BufferedImage img = ImageIO.read(f);
            int s = img.getWidth();
            px = new int[256];
            // Grayscale PNGs (stone, grass and leaf-litter tops): read the stored value. getRGB would put it through a
            // linear-to-sRGB conversion and show stone at about bababa where the game shows about 7f7f7f.
            boolean gray = img.getColorModel().getColorSpace().getType() == java.awt.color.ColorSpace.TYPE_GRAY;
            var ras = img.getRaster();
            for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) {
                int x = u * s / 16, y = v * s / 16;
                if (gray) {
                    int g = ras.getSample(x, y, 0) * 255 / ((1 << img.getColorModel().getComponentSize(0)) - 1);
                    int al = ras.getNumBands() > 1 ? ras.getSample(x, y, 1) * 255 / ((1 << img.getColorModel().getComponentSize(1)) - 1) : 255;
                    px[v * 16 + u] = (al << 24) | (g << 16) | (g << 8) | g;
                } else px[v * 16 + u] = img.getRGB(x, y);
            }
        } catch (Exception e) { px = null; }
        cache.put(name, px);
        return px;
    }

    /**
     * Round 7: glow sprites. Each point the plan lists is projected, skipped when a solid block stands between it and
     * the camera, and drawn as a small soft dot of the palette's sprite color into the glow buffer, so bloom spreads it
     * the way a particle reads in game. Sprites give no light: they never change the light the checks measure.
     */
    static void sprites(CavePlan p, Cam c, float[] glow, int w, int h, double fx, double fy, double fz, double rx, double rz,
                        double ux, double uy, double uz, double tan, double aspect, boolean daylight) {
        if (p.sprites.isEmpty()) return;
        float cr = ((p.spriteRgb >> 16) & 255) / 255f, cg = ((p.spriteRgb >> 8) & 255) / 255f, cb = (p.spriteRgb & 255) / 255f;
        float k = daylight ? 0.6f : 1.6f;
        for (double[] s : p.sprites) {
            double vx = s[0] - c.x(), vy = s[1] - c.y(), vz = s[2] - c.z();
            double depth = vx * fx + vy * fy + vz * fz;
            if (depth < 0.5 || depth > 90) continue;
            double sx = (vx * rx + vz * rz) / depth / (tan * aspect), sy = (vx * ux + vy * uy + vz * uz) / depth / tan;
            if (Math.abs(sx) > 1.05 || Math.abs(sy) > 1.05) continue;
            if (blocked(p, c.x(), c.y(), c.z(), s[0], s[1], s[2])) continue;
            double px = (sx + 1) / 2 * w, py = (1 - sy) / 2 * h;
            double rad = Math.max(1.6, 0.16 / depth / tan * h / 2);
            float pulse = (float) (0.75 + 0.25 * Math.sin(s[3] * Math.PI * 2));
            int r0 = (int) Math.ceil(rad * 2.5);
            for (int yy = (int) py - r0; yy <= (int) py + r0; yy++) for (int xx = (int) px - r0; xx <= (int) px + r0; xx++) {
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                double d2 = ((xx + 0.5 - px) * (xx + 0.5 - px) + (yy + 0.5 - py) * (yy + 0.5 - py)) / (rad * rad);
                float a = (float) Math.exp(-d2 * 1.4) * k * pulse;
                if (a < 0.01f) continue;
                int i = (yy * w + xx) * 3;
                glow[i] += cr * a; glow[i + 1] += cg * a; glow[i + 2] += cb * a;
            }
        }
    }

    static boolean blocked(CavePlan p, double x0, double y0, double z0, double x1, double y1, double z1) {
        double d = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
        int steps = (int) Math.ceil(d / 0.2);
        for (int i = 1; i < steps; i++) {
            double t = i / (double) steps;
            int bx = (int) Math.floor(x0 + (x1 - x0) * t), by = (int) Math.floor(y0 + (y1 - y0) * t), bz = (int) Math.floor(z0 + (z1 - z0) * t);
            if (bx < 0 || bz < 0 || bx >= p.w || bz >= p.d) continue;
            String b = p.get(bx, by, bz);
            if (b.equals(Blocks.AIR) || b.startsWith("minecraft:light") || Blocks.passable(b) || Blocks.water(b)) continue;
            return true;
        }
        return false;
    }

    static void bloom(float[] glow, int w, int h) {
        int sw = w / 8, sh = h / 8;
        float[] small = new float[sw * sh * 3];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = (y * w + x) * 3, j = ((Math.min(sh - 1, y / 8)) * sw + Math.min(sw - 1, x / 8)) * 3;
            for (int c = 0; c < 3; c++) small[j + c] += glow[i + c] / 64f;
        }
        for (int pass = 0; pass < 3; pass++) small = blur(small, sw, sh, 4);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = (y * w + x) * 3, j = ((Math.min(sh - 1, y / 8)) * sw + Math.min(sw - 1, x / 8)) * 3;
            for (int c = 0; c < 3; c++) glow[i + c] = glow[i + c] * 0.15f + small[j + c] * 2.2f;
        }
    }

    static float[] blur(float[] a, int w, int h, int r) {
        float[] t = new float[a.length], o = new float[a.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) for (int c = 0; c < 3; c++) {
            float s = 0; int n = 0;
            for (int k = -r; k <= r; k++) { int xx = x + k; if (xx >= 0 && xx < w) { s += a[(y * w + xx) * 3 + c]; n++; } }
            t[(y * w + x) * 3 + c] = s / n;
        }
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) for (int c = 0; c < 3; c++) {
            float s = 0; int n = 0;
            for (int k = -r; k <= r; k++) { int yy = y + k; if (yy >= 0 && yy < h) { s += t[(yy * w + x) * 3 + c]; n++; } }
            o[(y * w + x) * 3 + c] = s / n;
        }
        return o;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Contact sheet, maps and swatches

    /** A top-down height map and a side view, drawn straight from the plan, with the gate, sign and passage marked. */
    static void maps(CavePlan p, File out) throws Exception {
        int k = 6;
        BufferedImage top = new BufferedImage(p.w * k, p.d * k + 40, BufferedImage.TYPE_INT_RGB);
        int lowest = ((Number) p.facts.get("lowest floor")).intValue();
        for (int x = 0; x < p.w; x++) for (int z = 0; z < p.d; z++) {
            int floorY = -1, ceilY = -1;
            for (int y = 1; y < p.h - 1; y++) if (Blocks.passable(p.get(x, y, z)) && !p.isVoid(x, y - 1, z) && !Blocks.passable(p.get(x, y - 1, z))) { floorY = y; break; }
            for (int y = p.h - 2; y > 0; y--) if (Blocks.passable(p.get(x, y, z))) { ceilY = y; break; }
            Color c;
            if (floorY < 0) c = new Color(28, 26, 30);
            else {
                float t = (float) Math.min(1, (floorY - lowest) / 16.0);
                float hgt = (float) Math.min(1, (ceilY - floorY) / 60.0);
                c = Color.getHSBColor(0.08f + 0.5f * t, 0.45f, 0.35f + 0.6f * hgt);
                if (Blocks.water(p.get(x, floorY, z)) || Blocks.water(p.get(x, floorY - 1, z))) c = new Color(60, 120, 210);
                if (p.isProtected(x, floorY, z)) c = c.darker();
                if (p.inRockfall(x, floorY, z)) c = new Color(230, 140, 40);
                if (p.inNiche(x, floorY, z)) c = new Color(240, 210, 90);
            }
            for (int i = 0; i < k; i++) for (int j = 0; j < k; j++) top.setRGB(x * k + i, z * k + j, c.getRGB());
        }
        File tf = new File(out, "map-top-down.png");
        mark(top, tf, p.gate[0], p.gate[2], k, 0xFF5050, "gate");
        mark(top, tf, p.spawn[0], p.spawn[2], k, 0xFFFFFF, "start and welcome sign");
        int[] c2 = p.targets.get("chamber two");
        mark(top, tf, c2[0], c2[2], k, 0x96C8FF, "chamber two (hidden)");
        text(tf, 8, p.d * k + 26, 14, false, "ffffff", "Top-down from the plan. Hue: floor height. Brightness: open height above. Orange: rockfall. Yellow: niche. Darker: hidden side.");
        ImageIO.write(top, "png", tf);
        BufferedImage side = new BufferedImage(p.w * k, p.h * k + 40, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < p.w; x++) for (int y = 0; y < p.h; y++) {
            int open = 0;
            for (int z = 0; z < p.d; z++) if (Blocks.passable(p.get(x, y, z))) open++;
            Color c = open == 0 ? new Color(28, 26, 30) : Color.getHSBColor(0.58f, 0.35f, 0.25f + 0.7f * Math.min(1f, open / 70f));
            for (int i = 0; i < k; i++) for (int j = 0; j < k; j++) side.setRGB(x * k + i, (p.h - 1 - y) * k + j, c.getRGB());
        }
        File sf = new File(out, "map-side.png");
        for (int hgt = 0; hgt <= 60; hgt += 10) {
            int y = (p.h - 1 - (lowest + hgt)) * k;
            fill(side, 0, y, p.w * k, 1, 0x5AFFFFFF);
            text(sf, 4, y - 2, 12, false, "ffffff", hgt + " blocks");
        }
        text(sf, 8, p.h * k + 26, 14, false, "ffffff", "Side view from the plan, looking north. Brightness: how much open space is behind each block. Lines every 10 blocks above the lowest floor.");
        ImageIO.write(side, "png", sf);
    }

    static void mark(BufferedImage img, File f, int x, int z, int k, int rgb, String label) {
        disc(img, x * k, z * k, 7, rgb);
        text(f, x * k + 10, z * k + 5, 14, true, String.format("%06x", rgb), label);
    }

    void swatches(Map<String, Palette> pals, File out) throws Exception {
        int tile = 48, rowH = 120, labelW = 230;
        int cols = 0;
        Map<String, List<String>> rows = new LinkedHashMap<>();
        for (Palette p : pals.values()) {
            List<String> b = new ArrayList<>();
            for (String s : p.solids()) if (!b.contains(s)) b.add(s);
            for (String s : p.decor()) if (!b.contains(s)) b.add(s);
            b.add(p.lip());
            rows.put(p.label() + " (" + p.id() + ")", b);
            cols = Math.max(cols, b.size());
        }
        BufferedImage img = new BufferedImage(labelW + cols * (tile + 8) + 10, rows.size() * rowH + 60, BufferedImage.TYPE_INT_RGB);
        File sw = new File(out, "palette-swatches.png");
        fill(img, 0, 0, img.getWidth(), img.getHeight(), 0xFF1E1E22);
        text(sw, 10, 32, 20, true, "ffffff", "Waycave palettes: the blocks each one uses (textures from the game client, not committed)");
        int r = 0;
        for (var e : rows.entrySet()) {
            int y = 50 + r * rowH;
            text(sw, 10, y + 30, 15, true, "ffffff", e.getKey());
            int c = 0;
            for (String b : e.getValue()) {
                int x = labelW + c * (tile + 8);
                String data = "minecraft:" + b + (b.equals("cave_vines") ? "[berries=true]" : "");
                int[] px = load(texture(data, 2));
                if (px != null) for (int v = 0; v < tile; v++) for (int u = 0; u < tile; u++) {
                    int argb = px[(v * 16 / tile) * 16 + u * 16 / tile];
                    if ((argb >>> 24) > 128) img.setRGB(x + u, y + 8 + v, argb | 0xFF000000);
                }
                String s = b.replace('_', ' ');
                text(sw, x, y + tile + 22, 10, false, "c8c8c8", s.length() > 11 ? s.substring(0, 11) : s);
                if (s.length() > 11) text(sw, x, y + tile + 34, 10, false, "c8c8c8", s.substring(11, Math.min(s.length(), 22)));
                c++;
            }
            r++;
        }
        ImageIO.write(img, "png", sw);
    }
}
