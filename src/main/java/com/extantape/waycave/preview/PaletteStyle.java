package com.extantape.waycave.preview;

import java.util.List;
import java.util.Map;

/**
 * Round 8 (scratch): a palette's style beyond its blocks. The garden:, sig: and gates: keys in palettes.yml set statics
 * in Garden, Features and GateDesign, so the plugin and the concept renders build the same cave from the same entry.
 * One build at a time: the statics are global until per-palette config replaces them (about a day, see DESIGN.md).
 */
public final class PaletteStyle {
    private PaletteStyle() {}

    /**
     * Held by whoever is laying out a cave with these statics: the preview's build, or a live cave rebuild's dry run.
     * Take it with compareAndSet(false, true) before {@link #use}, and give it back once the layout is done.
     */
    public static final java.util.concurrent.atomic.AtomicBoolean IN_USE = new java.util.concurrent.atomic.AtomicBoolean();

    static final String[] DEF = {Features.W_BARK, Features.W_LIGHT_A, Features.W_LIGHT_B, Features.W_LEAF_A, Features.W_LEAF_B,
        Features.W_TOP_A, Features.W_TOP_B, Features.W_STRAND, Features.M_BARK, Features.M_KNOT, Features.M_LIGHT, Features.M_LEAF, Features.M_TOP};
    static final double DEF_BERRY = Features.W_BERRY;
    static final String[] DEF8 = {Features.G_STEM, Features.G_BAND, Features.G_CAP, Features.G_UNDER, Features.G_LIGHT, Features.G_STRAND,
        Features.B_BARK, Features.B_LEAF, Features.B_TOP, Features.B_ACCENT, Features.B_LIGHT, Features.B_HANG};

    /** Puts every per-palette static back to the plain Waycave defaults. */
    public static void reset() {
        Features.W_BARK = DEF[0]; Features.W_LIGHT_A = DEF[1]; Features.W_LIGHT_B = DEF[2]; Features.W_LEAF_A = DEF[3];
        Features.W_LEAF_B = DEF[4]; Features.W_TOP_A = DEF[5]; Features.W_TOP_B = DEF[6]; Features.W_STRAND = DEF[7];
        Features.M_BARK = DEF[8]; Features.M_KNOT = DEF[9]; Features.M_LIGHT = DEF[10]; Features.M_LEAF = DEF[11]; Features.M_TOP = DEF[12];
        Features.W_BERRY = DEF_BERRY;
        Features.G_STEM = DEF8[0]; Features.G_BAND = DEF8[1]; Features.G_CAP = DEF8[2]; Features.G_UNDER = DEF8[3];
        Features.G_LIGHT = DEF8[4]; Features.G_STRAND = DEF8[5]; Features.B_BARK = DEF8[6]; Features.B_LEAF = DEF8[7];
        Features.B_TOP = DEF8[8]; Features.B_ACCENT = DEF8[9]; Features.B_LIGHT = DEF8[10]; Features.B_HANG = DEF8[11];
        Features.B_ACCENT_N = 0; Features.B_CORE = null;
        Garden.reset();
        GateDesign.OVERRIDE = null;
    }

    /** Applies a palette's sig: map (signature tree blocks). */
    public static void apply(Map<?, ?> sig) {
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
                case "gstem" -> Features.G_STEM = v;
                case "gband" -> Features.G_BAND = v;
                case "gcap" -> Features.G_CAP = v;
                case "gunder" -> Features.G_UNDER = v;
                case "glight" -> Features.G_LIGHT = v;
                case "gstrand" -> Features.G_STRAND = v;
                case "bbark" -> Features.B_BARK = v;
                case "bleaf" -> Features.B_LEAF = v;
                case "btop" -> Features.B_TOP = v;
                case "baccent" -> Features.B_ACCENT = v;
                case "bcore" -> Features.B_CORE = v;
                case "baccentn" -> Features.B_ACCENT_N = Integer.parseInt(v);
                case "blight" -> Features.B_LIGHT = v;
                case "bhang" -> Features.B_HANG = v;
                default -> throw new IllegalArgumentException("sig key " + k);
            }
        }
    }

    public static GateDesign.Signature gate(Map<?, ?> m) {
        return new GateDesign.Signature(String.valueOf(m.get("world")), String.valueOf(m.get("shape")),
            String.valueOf(m.get("main")), String.valueOf(m.get("accent")), String.valueOf(m.get("keystone")),
            String.valueOf(m.get("detail")), String.valueOf(m.get("glass")));
    }

    /**
     * Resets, then applies the named palette's sig:, garden: and gates: entries from a palettes.yml root. A palette with
     * none of them builds the plain way. The gate cycles through the palette's worlds by seed.
     */
    @SuppressWarnings("unchecked")
    public static void use(Map<String, Object> root, String id, long seed) {
        reset();
        if (root == null) return;
        Object all = root.get("palettes");
        if (!(all instanceof Map<?, ?> pals) || !(pals.get(id) instanceof Map<?, ?> body)) return;
        apply((Map<?, ?>) body.get("sig"));
        if (body.get("garden") instanceof Map<?, ?> g) Garden.apply(g);
        if (root.get("gates") instanceof Map<?, ?> gates && gates.get(id) instanceof List<?> gs && !gs.isEmpty())
            GateDesign.OVERRIDE = gate((Map<?, ?>) gs.get((int) Math.floorMod(seed, (long) gs.size())));
    }
}
