package com.extantape.waycave.preview;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every look a server has: the shipped palettes.yml, then each .yml file in the palettes folder beside it, in name
 * order. A server owner adds a look by dropping a file in that folder, in the same format as palettes.yml, and the look
 * command and the preview pick it up on their next read with no new jar (K975).
 *
 * A look is refused whole, with its file and the reason, when any block it names isn't on the safe lists (sig: and
 * gates: included), when its id is already taken by an earlier file, or when its file can't be read. Refusing one look
 * never stops the others.
 */
public final class Looks {
    private Looks() {}

    public static final String SHIPPED = "palettes.yml";
    public static final String FOLDER = "palettes";
    /** Words the look command uses itself, so no look may take them as an id. */
    public static final Set<String> RESERVED = Set.of("list", "reload");

    /**
     * What a read found.
     *
     * @param looks every look that passed, by id, in file order
     * @param sources the file each look came from, as palettes.yml or palettes/name.yml
     * @param root a palettes.yml-shaped map of every look that passed (palettes: and gates:), for {@link PaletteStyle#use}
     * @param problems every refusal, each starting with its file
     */
    public record Library(Map<String, Palette> looks, Map<String, String> sources, Map<String, Object> root, List<String> problems) {
        public List<String> ids() { return List.copyOf(looks.keySet()); }
    }

    /** Reads palettes.yml and the palettes folder in this data folder. Missing files are problems, never a throw. */
    public static Library load(File dataFolder) {
        List<Map.Entry<String, File>> files = new ArrayList<>();
        files.add(Map.entry(SHIPPED, new File(dataFolder, SHIPPED)));
        File[] own = new File(dataFolder, FOLDER).listFiles(f -> f.isFile() && f.getName().endsWith(".yml") && !f.getName().startsWith("."));
        if (own != null) {
            Arrays.sort(own, (a, b) -> a.getName().compareTo(b.getName()));
            for (File f : own) files.add(Map.entry(FOLDER + "/" + f.getName(), f));
        }
        Map<String, Palette> looks = new LinkedHashMap<>();
        Map<String, String> sources = new LinkedHashMap<>();
        Map<String, Object> bodies = new LinkedHashMap<>(), gates = new LinkedHashMap<>();
        Map<String, Object> root = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, File> e : files) {
            String name = e.getKey();
            Map<String, Object> fileRoot;
            try (FileReader r = new FileReader(e.getValue())) {
                Object read = new org.yaml.snakeyaml.Yaml().load(r);
                if (read != null && !(read instanceof Map)) { problems.add(name + ": isn't a set of keys, so none of its looks were read"); continue; }
                @SuppressWarnings("unchecked") Map<String, Object> m = read == null ? Map.of() : (Map<String, Object>) read;
                fileRoot = m;
            } catch (IOException | RuntimeException ex) {
                problems.add(name + ": can't be read, so none of its looks were read: " + ex.getMessage());
                continue;
            }
            if (name.equals(SHIPPED)) {
                // The ambient switches apply to every look, so only the shipped file sets them.
                for (String k : List.of("ambient-particles", "ambient-sounds")) if (fileRoot.containsKey(k)) root.put(k, fileRoot.get(k));
            }
            readFile(name, fileRoot, looks, sources, bodies, gates, problems);
        }
        root.put("palettes", Collections.unmodifiableMap(bodies));
        root.put("gates", Collections.unmodifiableMap(gates));
        return new Library(Collections.unmodifiableMap(looks), Collections.unmodifiableMap(sources), Collections.unmodifiableMap(root), List.copyOf(problems));
    }

    /** Adds one file's looks to the library, or its problems. Package-private for the tests. */
    static void readFile(String name, Map<String, Object> fileRoot, Map<String, Palette> looks, Map<String, String> sources,
                         Map<String, Object> bodies, Map<String, Object> gates, List<String> problems) {
        if (!(fileRoot.get("palettes") instanceof Map)) { problems.add(name + ": has no palettes: section, so it adds no looks"); return; }
        List<String> found = new ArrayList<>();
        Map<String, Palette> read = Palette.readAll(fileRoot, found);
        for (String p : found) problems.add(name + ": " + p);
        Map<?, ?> fileBodies = fileRoot.get("palettes") instanceof Map<?, ?> m ? m : Map.of();
        Map<?, ?> fileGates = fileRoot.get("gates") instanceof Map<?, ?> g ? g : Map.of();
        if (fileRoot.containsKey("gates") && !(fileRoot.get("gates") instanceof Map)) problems.add(name + ": gates: must be a section, one list per look");
        for (Object id : fileGates.keySet()) {
            if (!fileBodies.containsKey(id)) problems.add(name + ": gates: names " + id + ", which this file doesn't define as a look");
        }
        for (Palette p : read.values()) {
            String id = p.id();
            if (RESERVED.contains(id)) { problems.add(name + ": " + id + ": the look command uses that word, so pick another id"); continue; }
            if (looks.containsKey(id)) {
                problems.add(name + ": " + id + ": already a look in " + sources.get(id) + ", so this one was left out; give it its own id");
                continue;
            }
            Object gateList = fileGates.get(id);
            List<String> style = styleProblems(id, (Map<?, ?>) fileBodies.get(id), gateList);
            if (!style.isEmpty()) { for (String s : style) problems.add(name + ": " + s); continue; }
            looks.put(id, p);
            sources.put(id, name);
            bodies.put(id, fileBodies.get(id));
            if (gateList != null) gates.put(id, gateList);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // sig: and gates:, which Palette.problems doesn't see

    static final Set<String> SIG_BLOCKS = Set.of("bark", "lightA", "lightB", "leafA", "leafB", "topA", "topB", "strand", "mbark", "knot",
        "light", "leaf", "top", "gstem", "gband", "gcap", "gunder", "glight", "gstrand", "bbark", "bleaf", "btop", "baccent", "bcore", "blight", "bhang");
    static final Set<String> SIG_NUMBERS = Set.of("berry", "baccentn");

    /**
     * Why a look's signature tree (sig:) or its gates (gates:) can't be used, or an empty list. Every block must be on the
     * safe lists; a block state may only set the axis.
     */
    static List<String> styleProblems(String id, Map<?, ?> body, Object gateList) {
        List<String> out = new ArrayList<>();
        Object sig = body == null ? null : body.get("sig");
        if (sig != null && !(sig instanceof Map)) out.add(id + ": sig: must be a section");
        else if (sig instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String k = String.valueOf(e.getKey()), v = String.valueOf(e.getValue());
                if (SIG_NUMBERS.contains(k)) {
                    try { Double.parseDouble(v); } catch (NumberFormatException ex) { out.add(id + ": sig " + k + " must be a number"); }
                    if (k.equals("baccentn") && !v.matches("\\d{1,2}")) out.add(id + ": sig baccentn must be a whole number up to 99");
                } else if (SIG_BLOCKS.contains(k)) {
                    String b = block(v);
                    if (b == null) out.add(id + ": sig " + k + " " + v + " may only set the axis in brackets, like [axis=y]");
                    else if (!Palette.SAFE_SOLID.contains(b) && !Palette.SAFE_DECOR.contains(b)) out.add(id + ": sig " + k + " " + b + " isn't on the safe block list");
                } else {
                    out.add(id + ": sig has no key called " + k);
                }
            }
        }
        if (gateList == null) return out;
        if (!(gateList instanceof List<?> gs) || gs.isEmpty()) { out.add(id + ": gates: needs a list of one or more gates"); return out; }
        int n = 0;
        for (Object g : gs) {
            n++;
            if (!(g instanceof Map<?, ?> m)) { out.add(id + ": gate " + n + " must be a section"); continue; }
            String shape = str(m.get("shape")), main = str(m.get("main")), accent = block(str(m.get("accent"))),
                keystone = block(str(m.get("keystone"))), detail = str(m.get("detail")), glass = str(m.get("glass"));
            if (!GateDesign.OUTLINES.containsKey(shape) && !Arrays.asList(GateDesign.SHAPES).contains(shape))
                out.add(id + ": gate " + n + " has no shape called " + shape);
            try { GateDesign.family(main); } catch (IllegalArgumentException ex) { out.add(id + ": gate " + n + " main " + main + " isn't one of the gate stones"); }
            if (accent == null || !gateSolid(accent)) out.add(id + ": gate " + n + " accent " + m.get("accent") + " isn't on the safe block list");
            if (keystone == null || !gateSolid(keystone)) out.add(id + ": gate " + n + " keystone " + m.get("keystone") + " isn't on the safe block list");
            if (!Arrays.asList(GateDesign.DETAILS).contains(detail)) out.add(id + ": gate " + n + " detail " + detail + " must be lantern or soul_lantern");
            if (!Arrays.asList(GateDesign.GLASS).contains(glass)) out.add(id + ": gate " + n + " has no glass color called " + glass);
        }
        return out;
    }

    private static boolean gateSolid(String b) {
        if (Palette.SAFE_SOLID.contains(b)) return true;
        for (String[] pair : GateDesign.ACCENTS) if (Arrays.asList(pair).contains(b)) return true;
        return false;
    }

    private static String str(Object o) {
        if (o == null) return "";
        String s = String.valueOf(o).trim().toLowerCase(java.util.Locale.ROOT);
        return s.startsWith("minecraft:") ? s.substring(10) : s;
    }

    /** The bare block id, or null when a block state sets anything but the axis. */
    static String block(String v) {
        String s = str(v);
        int at = s.indexOf('[');
        if (at < 0) return s;
        if (!s.substring(at).matches("\\[axis=[xyz]]")) return null;
        return s.substring(0, at);
    }
}
