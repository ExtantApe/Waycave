package com.extantape.waycave;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * The one-time wording update. Text that older versions shipped as a default, and that's still stored word for word in
 * config.yml, gates.yml or the cave's BlueMap file, is rewritten to the current default, after a backup of each file.
 * Anything an admin wrote differs from every old default, so it's never touched. It runs once: a marker file stops it
 * from ever changing these again.
 */
final class WordingUpdate {
    static final String MARKER = "wording-updated.txt";
    static final String BACKUP = ".before-wording";

    static final String RETURN_LABEL = "<gold>Into the Waycave";
    static final String GREETING_LABEL = "<white><bold>Welcome to Waycave,\ntraveler!</bold>";
    static final String GREETING_LINE = "<gold><bold>Welcome to Waycave, traveler!</bold>";

    private record Text(String now, List<String> old) {}

    private static final Map<String, Text> CONFIG = new LinkedHashMap<>();
    static {
        add("cave.return-label", RETURN_LABEL, "<gold>Waycave", "<gold>Central Station", "<gold>Station");
        add("cave.station-label", GREETING_LABEL, "<white><bold>Waycave</bold>", "<white><bold>Central Station</bold>");
        add("cave.dead-label", "<white><name></white> <gray>(trail closed)",
            "<white><name></white> <gray>(line closed)", "<dark_gray><name> <gray>(line closed)");
        add("island-posts.label", "<gold>To the Waycave", "<gold>To the station");
        add("arrival.lobby-label", "<gold><bold>The Waycave</bold>", "<gold><bold>Central Station</bold>");
        add("messages.gate-locked", "<yellow>Costs <white><cost></white>. Buy at the start chamber's Trails board.",
            "<yellow>This trail costs <white><cost></white>. You can buy it at the Trails board in the start chamber. Click the board.",
            "<yellow>This line costs <white><cost></white>. You can buy it at the Trails board in the start chamber. Click the board.",
            "<yellow>This line costs <white><cost></white>. Buy it with <white>/buygate <world></white>.");
        add("messages.buy-done", "<green>The trail to <world> is open for you. Spent: <white><cost></white>.",
            "<green>The line to <world> is open for you. Spent: <white><cost></white>.");
        add("messages.gate-dead", "<gray>This trail has closed. The world it led to is gone.",
            "<gray>This line has closed. The world it led to is gone.");
        add("messages.island-post-confirm", "<gold>Click the post again to go to the Waycave.", "<gold>Click the post again to go to the station.");
        add("messages.nearest-none-escape", "<yellow>There's no waygate you can use in this world.",
            "<yellow>There's no waygate you can use in this world. <white><command></white> will take you to Central Station.");
    }

    private static final List<String> OLD_GREETINGS =
        List.of("<gold><bold>Welcome to the Waycave.</bold>", "<gold><bold>Welcome to Central Station.</bold>");
    /** Return gate labels older versions saved into gates.yml, with and without the color. */
    private static final List<String> OLD_GATE_LABELS =
        List.of("<gold>Central Station", "Central Station", "<gold>Station", "<gold>Waycave");
    private static final String OLD_LOBBY_LABEL = "<gold><bold>Central Station</bold>";

    private static void add(String key, String now, String... old) {
        CONFIG.put(key, new Text(now, List.of(old)));
    }

    private WordingUpdate() {}

    /** Rewrites old defaults in a config as read from the file, without the jar's defaults. Returns the keys changed. */
    static List<String> config(YamlConfiguration c) {
        List<String> changed = new ArrayList<>();
        CONFIG.forEach((key, text) -> {
            if (c.isString(key) && text.old().contains(c.getString(key))) {
                c.set(key, text.now());
                changed.add(key);
            }
        });
        List<String> welcome = new ArrayList<>(c.getStringList("arrival.welcome-text"));
        boolean greeted = false;
        for (int i = 0; i < welcome.size(); i++) {
            if (OLD_GREETINGS.contains(welcome.get(i))) {
                welcome.set(i, GREETING_LINE);
                greeted = true;
            }
        }
        if (greeted) {
            c.set("arrival.welcome-text", welcome);
            changed.add("arrival.welcome-text");
        }
        return changed;
    }

    /**
     * Rewrites old default labels on gates that lead into the cave, to the labels the settings give now. Returns the ids
     * changed. A gate with no label of its own already follows the settings.
     */
    static List<String> gates(Collection<Gate> gates, String caveWorld, String returnLabel, String lobbyLabel) {
        List<String> changed = new ArrayList<>();
        for (Gate g : gates) {
            if (g.label == null || !g.destination.equals(caveWorld)) continue;
            String now = OLD_LOBBY_LABEL.equals(g.label) ? lobbyLabel : OLD_GATE_LABELS.contains(g.label) ? returnLabel : null;
            if (now == null || now.equals(g.label)) continue;
            g.label = now;
            changed.add(g.id);
        }
        return changed;
    }

    /** The cave's BlueMap file, with an old default map name replaced, or null when there's nothing to change. */
    static String blueMap(String text) {
        String changed = text.replaceAll("(?m)^name: \"Central Station\"[ \\t]*$", "name: \"Waycave\"");
        return changed.equals(text) ? null : changed;
    }

    /** A copy of the file beside it, or in {@code folder}, never writing over an earlier backup. */
    static File backUp(File file, File folder) throws IOException {
        File to = new File(folder, file.getName() + BACKUP);
        for (int n = 2; to.exists(); n++) to = new File(folder, file.getName() + BACKUP + "-" + n);
        Files.createDirectories(folder.toPath());
        Files.copy(file.toPath(), to.toPath());
        return to;
    }

    /** config.yml, before the settings are read. False means it couldn't be done, so it's tried again next start. */
    static boolean updateConfig(File dataFolder, Logger log) {
        File file = new File(dataFolder, "config.yml");
        if (new File(dataFolder, MARKER).exists() || !file.exists()) return true;
        try {
            YamlConfiguration c = new YamlConfiguration();
            c.options().parseComments(true);
            c.load(file);
            List<String> changed = config(c);
            if (changed.isEmpty()) return true;
            File backup = backUp(file, dataFolder);
            GateStore.writeAtomically(file, c.saveToString());
            log.info("Updated old default wording in config.yml: " + String.join(", ", changed) + ". The old file is " + backup.getName() + ".");
            return true;
        } catch (IOException | InvalidConfigurationException e) {
            log.log(Level.WARNING, "Couldn't update old wording in config.yml, so it stays as it is", e);
            return false;
        }
    }

    /** The cave's BlueMap file, if there's one with the old name. Its backup goes in Waycave's own folder. */
    static boolean updateBlueMap(File dataFolder, Logger log) {
        File file = new File(dataFolder.getParentFile(), "BlueMap/maps/waycave.conf");
        if (new File(dataFolder, MARKER).exists() || !file.exists()) return true;
        try {
            String text = blueMap(Files.readString(file.toPath()));
            if (text == null) return true;
            File backup = backUp(file, dataFolder);
            GateStore.writeAtomically(file, text);
            log.info("Renamed the cave's BlueMap map to Waycave. The old file is " + backup.getName()
                + " in plugins/Waycave. Run /bluemap reload to show it.");
            return true;
        } catch (IOException e) {
            log.log(Level.WARNING, "Couldn't rename the cave's BlueMap map, so it stays as it is", e);
            return false;
        }
    }
}
