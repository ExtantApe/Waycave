package com.extantape.waycave.preview;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A server's own looks (K975): files in the palettes folder load beside the shipped six, and any look that names an
 * unsafe block, reuses an id or can't be read is refused with its file named, without stopping the rest.
 */
class LooksTest {
    @TempDir Path data;

    static final Set<String> SHIPPED = Set.of("waywillow", "waymaple", "warpglow", "palebloom", "warpglow-full", "palebloom-full");

    /** The smallest look that passes, under an id. */
    static String look(String id) {
        return look(id, "floor: [moss_block]");
    }

    static String look(String id, String floorLine) {
        return """
            palettes:
              %s:
                label: A made-up look
                strata: [stone, andesite]
                %s
                column: [mossy_cobblestone]
                landmark: [andesite]
                lip: mossy_cobblestone_wall
                water: {shape: pool}
            """.formatted(id, floorLine);
    }

    void shipped() throws IOException {
        try (InputStream in = LooksTest.class.getResourceAsStream("/palettes.yml")) {
            Files.copy(in, data.resolve("palettes.yml"));
        }
    }

    void own(String name, String yaml) throws IOException {
        Files.createDirectories(data.resolve("palettes"));
        Files.writeString(data.resolve("palettes").resolve(name), yaml);
    }

    static void refused(Looks.Library lib, String file, String words) {
        assertTrue(lib.problems().stream().anyMatch(p -> p.startsWith(file + ": ") && p.contains(words)),
            "expected a refusal from " + file + " with '" + words + "', got " + lib.problems());
    }

    @Test
    void theShippedSixLoadWithNoFolderAndNoProblems() throws IOException {
        shipped();
        var lib = Looks.load(data.toFile());
        assertEquals(List.of(), lib.problems());
        assertEquals(SHIPPED, lib.looks().keySet());
        lib.sources().values().forEach(s -> assertEquals("palettes.yml", s));
        // The shipped gates and signature trees come through for the preview and the rebuild.
        assertTrue(((Map<?, ?>) lib.root().get("gates")).containsKey("warpglow"));
        assertTrue(((Map<?, ?>) ((Map<?, ?>) lib.root().get("palettes")).get("warpglow")).containsKey("sig"));
    }

    @Test
    void aFileInTheFolderAddsALook() throws IOException {
        shipped();
        own("mossy.yml", look("mossy"));
        var lib = Looks.load(data.toFile());
        assertEquals(List.of(), lib.problems());
        assertTrue(lib.looks().containsKey("mossy"));
        assertEquals("palettes/mossy.yml", lib.sources().get("mossy"));
        assertEquals(7, lib.looks().size());
    }

    @Test
    void anUnsafeBlockRefusesThatLookOnly() throws IOException {
        shipped();
        own("a.yml", look("boom", "floor: [tnt]"));
        own("b.yml", look("fine"));
        var lib = Looks.load(data.toFile());
        refused(lib, "palettes/a.yml", "tnt isn't on the safe block list");
        assertFalse(lib.looks().containsKey("boom"));
        assertTrue(lib.looks().containsKey("fine"), "one bad file never stops the others");
    }

    @Test
    void aDuplicateIdKeepsTheFirstAndNamesIt() throws IOException {
        shipped();
        own("copy.yml", look("warpglow"));
        var lib = Looks.load(data.toFile());
        refused(lib, "palettes/copy.yml", "already a look in palettes.yml");
        assertEquals("palettes.yml", lib.sources().get("warpglow"));
    }

    @Test
    void theCommandsOwnWordsArentIds() throws IOException {
        own("words.yml", look("list") + look("reload").replace("palettes:\n", ""));
        var lib = Looks.load(data.toFile());
        refused(lib, "palettes/words.yml", "list: the look command uses that word");
        refused(lib, "palettes/words.yml", "reload: the look command uses that word");
        assertTrue(lib.looks().isEmpty());
    }

    @Test
    void brokenYamlRefusesTheWholeFile() throws IOException {
        shipped();
        own("broken.yml", "palettes:\n  oops: [unclosed\n");
        own("list.yml", "- just\n- a list\n");
        own("empty.yml", "");
        var lib = Looks.load(data.toFile());
        refused(lib, "palettes/broken.yml", "can't be read");
        refused(lib, "palettes/list.yml", "isn't a set of keys");
        refused(lib, "palettes/empty.yml", "has no palettes: section");
        assertEquals(SHIPPED, lib.looks().keySet());
    }

    @Test
    void aMissingShippedFileIsAProblemNotAThrow() {
        var lib = Looks.load(data.toFile());
        refused(lib, "palettes.yml", "can't be read");
        assertTrue(lib.looks().isEmpty());
    }

    @Test
    void onlyYmlFilesAreRead() throws IOException {
        shipped();
        own("notes.txt", "not a look");
        own(".hidden.yml", look("hidden"));
        own("mossy.yaml", look("mossy"));
        var lib = Looks.load(data.toFile());
        assertEquals(List.of(), lib.problems());
        assertEquals(SHIPPED, lib.looks().keySet());
    }

    @Test
    void filesAreReadInNameOrder() throws IOException {
        own("b.yml", look("second"));
        own("a.yml", look("first"));
        var lib = Looks.load(data.toFile());
        assertEquals(List.of("first", "second"), lib.ids());
    }

    @Test
    void anUnsafeSignatureTreeIsRefused() throws IOException {
        own("sig.yml", look("tree") + "    sig:\n      bark: tnt\n");
        own("sig2.yml", look("tree2") + "    sig:\n      bark: \"minecraft:oak_log[waterlogged=true]\"\n");
        own("sig3.yml", look("tree3") + "    sig:\n      launch: stone\n");
        own("sig4.yml", look("tree4") + "    sig:\n      berry: lots\n");
        var lib = Looks.load(data.toFile());
        refused(lib, "palettes/sig.yml", "sig bark tnt isn't on the safe block list");
        refused(lib, "palettes/sig2.yml", "may only set the axis");
        refused(lib, "palettes/sig3.yml", "sig has no key called launch");
        refused(lib, "palettes/sig4.yml", "sig berry must be a number");
        assertTrue(lib.looks().isEmpty());
    }

    @Test
    void anAxisOnASafeBlockIsFine() {
        assertEquals("warped_hyphae", Looks.block("minecraft:warped_hyphae[axis=y]"));
        assertNull(Looks.block("oak_log[axis=y,waterlogged=true]"));
    }

    @Test
    void anUnsafeGateIsRefused() throws IOException {
        String gate = """
            gates:
              arched:
                - {shape: arch, main: tuff_bricks, accent: tnt, keystone: calcite, detail: torch, glass: plaid}
            """;
        own("gate.yml", look("arched") + gate);
        var lib = Looks.load(data.toFile());
        refused(lib, "palettes/gate.yml", "accent tnt isn't on the safe block list");
        refused(lib, "palettes/gate.yml", "detail torch must be lantern or soul_lantern");
        refused(lib, "palettes/gate.yml", "no glass color called plaid");
        assertFalse(lib.looks().containsKey("arched"));
    }

    @Test
    void aFileCantGiveGatesToAnotherFilesLook() throws IOException {
        shipped();
        own("steal.yml", look("mine") + """
            gates:
              warpglow:
                - {shape: arch, main: tuff_bricks, accent: stone, keystone: calcite, detail: lantern, glass: red}
            """);
        var lib = Looks.load(data.toFile());
        refused(lib, "palettes/steal.yml", "gates: names warpglow, which this file doesn't define");
        assertEquals("palettes.yml", lib.sources().get("warpglow"));
    }
}
