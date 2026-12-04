package com.extantape.waycave;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.GameMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * cave-stays.yml (K1031): for each player in the cave, the game mode, food, saturation and health they had on the way
 * in, so they get them back on the way out, after a quit, a crash or a stop included. A player's entry is removed as
 * they leave, so the file only ever holds the players in the cave or still owed their state. It's never shown to
 * another player and never leaves the server.
 *
 * <p>It fails closed. A value that can't be read is unknown, and an unknown value comes back as survival, full food
 * and full health ({@link Stay#UNKNOWN}). A file that can't be read is moved aside, kept for an admin, and replaced
 * by a fresh one that remembers when that happened ({@code lost-at}), so a player last seen before then is treated as
 * owed an unknown state.
 */
final class CaveStays {
    static final String FILE = "cave-stays.yml";

    /** What a player had on the way in. A null field is unknown and comes back as the fail-closed default. */
    record Stay(GameMode mode, Integer food, Float saturation, Double health) {
        static final Stay UNKNOWN = new Stay(null, null, null, null);
        static final int FULL_FOOD = 20;
        /** What a fresh player starts with, the vanilla default. */
        static final float DEFAULT_SATURATION = 5f;

        int foodOrFull() { return food == null ? FULL_FOOD : Math.clamp(food, 0, FULL_FOOD); }

        float saturationOrDefault(int food) {
            float s = saturation == null ? DEFAULT_SATURATION : saturation;
            return Math.clamp(s, 0f, food); // saturation can't be above the food level
        }

        /** Health to give back, between half a heart and the player's maximum. Unknown is full. */
        double healthOr(double max) {
            if (health == null || health.isNaN()) return max;
            return Math.clamp(health, Math.min(1.0, max), max);
        }

        Stay withMode(GameMode m) { return new Stay(m, food, saturation, health); }
    }

    private final File file;
    private final Logger log;
    private final Map<UUID, Stay> stays = new HashMap<>();
    /** When records were lost to an unreadable file, in epoch milliseconds, or 0. */
    private long lostAt;

    CaveStays(File file, Logger log) {
        this.file = file;
        this.log = log;
        load();
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(file);
        } catch (IOException | InvalidConfigurationException | RuntimeException e) {
            lostAt = System.currentTimeMillis();
            File aside = new File(file.getParentFile(), "cave-stays.broken-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".yml");
            try {
                Files.move(file.toPath(), aside.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveFailed) {
                log.log(Level.SEVERE, "Couldn't move the unreadable " + FILE + " aside", moveFailed);
            }
            log.log(Level.SEVERE, FILE + " can't be read, so it was moved to " + aside.getName() + ". Players who were in the"
                + " cave before now get survival, full food and full health when they leave, since what they had is unknown.", e);
            save();
            return;
        }
        lostAt = Math.max(0, y.getLong("lost-at", 0));
        ConfigurationSection players = y.getConfigurationSection("players");
        if (players == null) return;
        for (String id : players.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(id);
            } catch (IllegalArgumentException e) {
                log.warning(FILE + ": skipping " + id + ", which isn't a player id");
                continue;
            }
            ConfigurationSection p = players.getConfigurationSection(id);
            stays.put(uuid, p == null ? Stay.UNKNOWN : read(p));
        }
    }

    /** Each value on its own, so one bad value makes only that value unknown. */
    static Stay read(ConfigurationSection p) {
        GameMode mode = null;
        String m = p.getString("mode");
        if (m != null) {
            try {
                mode = GameMode.valueOf(m.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // unknown
            }
        }
        Integer food = p.isInt("food") ? p.getInt("food") : null;
        Float saturation = p.isDouble("saturation") || p.isInt("saturation") ? (float) p.getDouble("saturation") : null;
        Double health = p.isDouble("health") || p.isInt("health") ? p.getDouble("health") : null;
        if (food != null && (food < 0 || food > Stay.FULL_FOOD)) food = null;
        if (saturation != null && (saturation.isNaN() || saturation < 0)) saturation = null;
        if (health != null && (health.isNaN() || health <= 0)) health = null;
        return new Stay(mode, food, saturation, health);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(java.util.List.of(
            "What Waycave gives back to each player when they leave the cave: their game mode, food, saturation and health",
            "from the way in. Each entry is removed as the player leaves. A missing value means unknown, which gives back",
            "survival, full food and full health. Don't edit this while the server runs."));
        if (lostAt > 0) y.set("lost-at", lostAt);
        stays.forEach((uuid, s) -> {
            String at = "players." + uuid + ".";
            if (s.mode() != null) y.set(at + "mode", s.mode().name());
            if (s.food() != null) y.set(at + "food", s.food());
            if (s.saturation() != null) y.set(at + "saturation", (double) s.saturation());
            if (s.health() != null) y.set(at + "health", s.health());
            if (s.equals(Stay.UNKNOWN)) y.set(at + "unknown", true); // keeps an all-unknown entry in the file
        });
        try {
            // Written straight away and atomically, so a crash a moment later still finds it.
            GateStore.writeAtomically(file, y.saveToString());
        } catch (IOException e) {
            log.log(Level.SEVERE, "Couldn't save " + FILE + ". Players in the cave still get survival, full food and full"
                + " health when they leave if it can't be read later.", e);
        }
    }

    /** This player's entry, or null if they're owed nothing. */
    Stay get(UUID player) {
        return stays.get(player);
    }

    /**
     * Like {@link #get}, but a player with no entry who was last seen before records were lost is owed an unknown state.
     * lastSeen is the player's last logout in epoch milliseconds, 0 if never.
     */
    Stay owed(UUID player, long lastSeen) {
        Stay s = stays.get(player);
        if (s != null) return s;
        return lostAt > 0 && lastSeen > 0 && lastSeen < lostAt ? Stay.UNKNOWN : null;
    }

    void put(UUID player, Stay stay) {
        if (stay.equals(stays.put(player, stay))) return;
        save();
    }

    void remove(UUID player) {
        if (stays.remove(player) != null) save();
    }

    boolean lostRecords() { return lostAt > 0; }
}
