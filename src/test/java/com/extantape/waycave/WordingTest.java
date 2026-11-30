package com.extantape.waycave;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** No "station" or "line" in what players read, and old stored defaults brought up to date without touching custom text. */
class WordingTest {
    private static final Pattern OLD_WORDS = Pattern.compile("(?i)\\b(stations?|lines?)\\b");

    private static YamlConfiguration shipped() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
            WordingTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
    }

    @Test
    void noShippedTextPlayersReadSaysStationOrLine() {
        YamlConfiguration c = shipped();
        List<String> texts = new ArrayList<>();
        for (String key : c.getKeys(true)) {
            if (c.isString(key)) texts.add(key + ": " + c.getString(key));
            else if (c.isList(key)) texts.add(key + ": " + c.getList(key));
        }
        assertTrue(texts.size() > 50);
        for (String text : texts) {
            String value = text.substring(text.indexOf(": ") + 2);
            assertFalse(OLD_WORDS.matcher(value).find(), text);
        }
    }

    @Test
    void theShippedWordingIsTheAgreedWordingAndMatchesWhatTheUpdateWrites() {
        YamlConfiguration c = shipped();
        assertEquals("<gold>Into the Waycave", c.getString("cave.return-label"));
        assertEquals(WordingUpdate.GREETING_LABEL, c.getString("cave.station-label"));
        assertEquals(WordingUpdate.GREETING_LINE, c.getStringList("arrival.welcome-text").getFirst());
        assertEquals("<gold>Welcome to Waycave, traveler!", c.getString("messages.arrive-cave-chat"));
        assertEquals("<world>", c.getString("messages.arrive-title"));
        assertTrue(WordingUpdate.config(c).isEmpty(), "a fresh config has nothing old in it");
    }

    @Test
    void oldDefaultsInAConfigAreRewrittenAndCustomTextIsNot() {
        YamlConfiguration c = new YamlConfiguration();
        c.set("cave.return-label", "<gold>Waycave");
        c.set("cave.station-label", "<white><bold>Our Hub</bold>");
        c.set("island-posts.label", "<gold>To the station");
        c.set("messages.gate-dead", "<gray>This line has closed. The world it led to is gone.");
        c.set("messages.buy-done", "<green>My own words about a line.");
        c.set("arrival.welcome-text", List.of("<gold><bold>Welcome to the Waycave.</bold>", "<gray>My second line."));
        c.set("cave.platforms.Survival.label", "Survival Line");
        assertEquals(List.of("cave.return-label", "island-posts.label", "messages.gate-dead", "arrival.welcome-text"), WordingUpdate.config(c));
        assertEquals("<gold>Into the Waycave", c.getString("cave.return-label"));
        assertEquals("<gold>To the Waycave", c.getString("island-posts.label"));
        assertEquals("<white><bold>Our Hub</bold>", c.getString("cave.station-label"));
        assertEquals("<green>My own words about a line.", c.getString("messages.buy-done"));
        assertEquals("Survival Line", c.getString("cave.platforms.Survival.label"), "a custom label is the admin's");
        assertEquals(List.of(WordingUpdate.GREETING_LINE, "<gray>My second line."), c.getStringList("arrival.welcome-text"));
        assertTrue(WordingUpdate.config(c).isEmpty(), "running it again changes nothing");
    }

    private static Gate gate(String id, String destination, String label) {
        Gate g = new Gate(id, "meadow", 0, 64, 0, BlockFace.NORTH, destination);
        g.label = label;
        return g;
    }

    @Test
    void onlyOldDefaultLabelsOnGatesIntoTheCaveAreRewritten() {
        Gate old = gate("return-meadow", "cave", "<gold>Central Station");
        Gate older = gate("return-b", "cave", "<gold>Waycave");
        Gate lobby = gate("return-lobby", "cave", "<gold><bold>Central Station</bold>");
        Gate custom = gate("return-c", "cave", "<gold>Central Station!");
        Gate none = gate("return-d", "cave", null);
        Gate elsewhere = gate("shortcut", "meadow", "<gold>Central Station");
        assertEquals(List.of("return-meadow", "return-b", "return-lobby"),
            WordingUpdate.gates(List.of(old, older, lobby, custom, none, elsewhere), "cave", "<gold>Into the Waycave", "<gold>Lobby way in"));
        assertEquals("<gold>Into the Waycave", old.label);
        assertEquals("<gold>Into the Waycave", older.label);
        assertEquals("<gold>Lobby way in", lobby.label);
        assertEquals("<gold>Central Station!", custom.label);
        assertNull(none.label);
        assertEquals("<gold>Central Station", elsewhere.label);
    }

    @Test
    void theBlueMapNameChangesOnlyWhenItIsTheOldDefault() {
        assertEquals("a: 1\nname: \"Waycave\"\nb: 2\n", WordingUpdate.blueMap("a: 1\nname: \"Central Station\"\nb: 2\n"));
        assertNull(WordingUpdate.blueMap("name: \"Our caves\"\n# name: \"Central Station\"\n"));
    }

    @Test
    void theFilesAreBackedUpKeepTheirCommentsAndTheMarkerStopsASecondRun(@TempDir Path dir) throws IOException {
        File data = Files.createDirectories(dir.resolve("plugins/Waycave")).toFile();
        Path config = data.toPath().resolve("config.yml");
        String before = "# my notes\ncave:\n  return-label: \"<gold>Waycave\"   # over return gates\n";
        Files.writeString(config, before);
        java.util.logging.Logger log = java.util.logging.Logger.getLogger("wording-test");
        assertTrue(WordingUpdate.updateConfig(data, log));
        assertTrue(Files.readString(config).contains("Into the Waycave"));
        assertTrue(Files.readString(config).contains("# my notes") && Files.readString(config).contains("# over return gates"));
        assertEquals(before, Files.readString(data.toPath().resolve("config.yml.before-wording")));
        Files.writeString(data.toPath().resolve(WordingUpdate.MARKER), "done");
        Files.writeString(config, before);
        assertTrue(WordingUpdate.updateConfig(data, log));
        assertEquals(before, Files.readString(config), "once only");
        // A second backup never writes over the first.
        assertEquals("config.yml.before-wording-2", WordingUpdate.backUp(config.toFile(), data).getName());
    }

    @Test
    void aBrokenConfigIsLeftAsItIs(@TempDir Path dir) throws IOException {
        File data = dir.toFile();
        Files.writeString(dir.resolve("config.yml"), "cave: [unclosed\n");
        assertFalse(WordingUpdate.updateConfig(data, java.util.logging.Logger.getLogger("wording-test")));
        assertEquals("cave: [unclosed\n", Files.readString(dir.resolve("config.yml")));
    }

    @Test
    void anArrivalCountsOnlyInTheWorldTheGateLedToAndOnlySoon() {
        ArrivalNotice.Trip trip = new ArrivalNotice.Trip("meadow", 1000);
        assertTrue(trip.arrived("meadow", 1000 + ArrivalNotice.WAIT_MS));
        assertFalse(trip.arrived("survival", 2000));
        assertFalse(trip.arrived("meadow", 1001 + ArrivalNotice.WAIT_MS));
    }
}
