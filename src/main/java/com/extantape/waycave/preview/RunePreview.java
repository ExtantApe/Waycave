package com.extantape.waycave.preview;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Look-only preview of the K1076 rune ring, for a throwaway server. One ring at a time, made of display
 * entities that are never saved. It has no travel, no permission and no gate behind it: it shows how the ring
 * looks far away, on approach and up close, and how the stand-still countdown reads. The real portal is a
 * gate with a rune style (see docs/k1076-rune-ring.md) and comes only after the owner has seen this.
 */
final class RunePreview {
    private static final String[] GLYPHS = {"ᚠ", "ᚢ", "ᚦ", "ᚨ", "ᚱ", "ᚲ", "ᚷ", "ᚹ", "ᚺ", "ᚾ", "ᛁ", "ᛃ"};
    static final double RADIUS = 1.5, FAR = 12, NEAR = 3, INSIDE = 1.2;
    static final int STAND_TICKS = 5 * 20;

    /** Palettes the owner can compare. Dim is the colour far away, lit the colour when the rune is on. */
    record Look(String name, TextColor dim, TextColor lit, Color particle) {}
    static final List<Look> LOOKS = List.of(
        new Look("moon", TextColor.color(0x5A6A80), TextColor.color(0xBFE4FF), Color.fromRGB(0xBF, 0xE4, 0xFF)),
        new Look("ember", TextColor.color(0x7A5A40), TextColor.color(0xFFC46B), Color.fromRGB(0xFF, 0xC4, 0x6B)),
        new Look("moss", TextColor.color(0x4F6B55), TextColor.color(0xA8FFB0), Color.fromRGB(0xA8, 0xFF, 0xB0)));

    private final JavaPlugin plugin;
    private final List<TextDisplay> runes = new ArrayList<>();
    private TextDisplay label;
    private Location center;
    private Look look = LOOKS.get(0);
    private boolean calm;
    private BukkitTask task;
    private int standing;
    private boolean quiet = true;

    RunePreview(JavaPlugin plugin) { this.plugin = plugin; }

    boolean active() { return center != null; }

    void place(Location at, String lookName) {
        remove();
        for (Look l : LOOKS) if (l.name().equalsIgnoreCase(lookName)) look = l;
        center = at.clone();
        World w = at.getWorld();
        for (int i = 0; i < GLYPHS.length; i++) {
            double a = Math.PI * 2 * i / GLYPHS.length;
            Location l = new Location(w, at.getX() + Math.cos(a) * RADIUS, at.getY() + 1.6 + Math.sin(a) * RADIUS, at.getZ());
            TextDisplay d = w.spawn(l, TextDisplay.class, t -> {
                t.setPersistent(false);
                t.setBillboard(Display.Billboard.CENTER);
                t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                t.setDefaultBackground(false);
                t.setSeeThrough(false);
                t.setShadowed(false);
                t.setViewRange(1.0f);
                t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1.6f, 1.6f, 1.6f), new AxisAngle4f()));
            });
            d.text(Component.text(GLYPHS[i], look.dim()));
            runes.add(d);
        }
        label = w.spawn(at.clone().add(0, 3.6, 0), TextDisplay.class, t -> {
            t.setPersistent(false);
            t.setBillboard(Display.Billboard.CENTER);
            t.setDefaultBackground(false);
            t.setBackgroundColor(Color.fromARGB(190, 0, 0, 0));
            t.setViewRange(0.5f);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1.4f, 1.4f, 1.4f), new AxisAngle4f()));
            t.text(Component.empty());
        });
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 2, 2);
    }

    void setCalm(boolean on) { calm = on; }
    boolean calm() { return calm; }

    void remove() {
        if (task != null) task.cancel();
        task = null;
        for (Entity e : runes) e.remove();
        runes.clear();
        if (label != null) label.remove();
        label = null;
        center = null;
        standing = 0;
    }

    /** How many of the twelve runes are lit at this distance: none past FAR, all from NEAR in. */
    static int lit(double distance) {
        if (distance >= FAR) return 0;
        if (distance <= NEAR) return GLYPHS.length;
        return (int) Math.ceil((FAR - distance) / (FAR - NEAR) * GLYPHS.length);
    }

    private void tick() {
        if (center == null || !center.getChunk().isLoaded()) return;
        Player nearest = null;
        double best = Double.MAX_VALUE;
        for (Player p : center.getWorld().getPlayers()) {
            double d = p.getLocation().distance(center.clone().add(0, 1.6, 0));
            if (d < best) { best = d; nearest = p; }
        }
        int on = nearest == null ? 0 : lit(best);
        for (int i = 0; i < runes.size(); i++) {
            boolean lit = i < on;
            runes.get(i).text(Component.text(GLYPHS[i], lit ? look.lit() : look.dim()));
            runes.get(i).setBrightness(lit ? new Display.Brightness(15, 15) : new Display.Brightness(0, 4));
        }
        boolean inside = nearest != null && Math.abs(nearest.getLocation().getX() - center.getX()) < INSIDE
            && Math.abs(nearest.getLocation().getZ() - center.getZ()) < INSIDE
            && Math.abs(nearest.getLocation().getY() - center.getY()) < 2.5;
        if (nearest != null && best <= NEAR + 1) {
            if (inside) {
                standing += 2;
                int left = (STAND_TICKS - standing + 19) / 20;
                label.text(Component.text("The Magic Meadow", NamedTextColor.WHITE).appendNewline().append(Component.text(left > 0 ? "Stand still: " + left : "Preview only, you would travel now", NamedTextColor.YELLOW)));
                if (standing >= STAND_TICKS) standing = 0;
            } else {
                standing = 0;
                label.text(Component.text("The Magic Meadow", NamedTextColor.WHITE).appendNewline().append(Component.text("Stand still to travel", NamedTextColor.YELLOW)));
            }
        } else {
            standing = 0;
            label.text(Component.empty());
        }
        if (!calm && on > 0 && nearest != null) {
            Particle.DustOptions dust = new Particle.DustOptions(look.particle(), 1.0f);
            double a = Math.random() * Math.PI * 2;
            Location l = new Location(center.getWorld(), center.getX() + Math.cos(a) * RADIUS, center.getY() + 1.6 + Math.sin(a) * RADIUS, center.getZ());
            center.getWorld().spawnParticle(Particle.DUST, l, 1, 0.05, 0.05, 0.05, 0, dust);
        }
    }
}
