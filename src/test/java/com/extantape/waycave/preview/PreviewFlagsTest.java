package com.extantape.waycave.preview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The preview's test flags (autostart and admins) can't turn on by accident on a live server: they need a loopback
 * server-ip and the throwaway marker file, and anything less ignores both flags and says why.
 */
class PreviewFlagsTest {
    @ParameterizedTest
    @CsvSource({
        "127.0.0.1, true, true",
        "127.0.0.1, false, false",
        "192.168.1.20, true, false",
        "192.168.1.20, false, false",
        "'', true, false",
        "'', false, false",
        "0.0.0.0, true, false",
        "0.0.0.0, false, false"
    })
    void everyPreviewEntryPointNeedsTheSameGuard(String ip, boolean marker, boolean allowed) {
        PreviewFlags flags = PreviewFlags.of("true", "TestAdmin", ip, marker);
        assertEquals(allowed, flags.shouldResume(false), "autostart alone");
        assertEquals(allowed, flags.admins.contains("testadmin"));

        PreviewFlags noFlags = PreviewFlags.of(null, null, ip, marker);
        assertEquals(allowed, noFlags.shouldResume(true), "saved file alone");
        assertFalse(noFlags.shouldResume(false), "nothing to resume");
        assertEquals(allowed, noFlags.allowed(), "command alone");
        assertEquals(!allowed, noFlags.deniedReason != null, "reason for the log");
    }

    @Test
    void aMarkerDirectoryCannotAllowAnyPreviewEntryPoint(@TempDir Path dir) throws Exception {
        Files.createDirectory(dir.resolve(PreviewFlags.MARKER));
        PreviewFlags flags = PreviewFlags.read("127.0.0.1", dir.toFile());
        assertFalse(flags.shouldResume(false));
        assertFalse(flags.shouldResume(true));
        assertFalse(flags.allowed());
        assertTrue(flags.deniedReason.contains(PreviewFlags.MARKER));
    }

    @Test
    void throwawayServerKeepsBothFlags() {
        PreviewFlags f = PreviewFlags.of("20261129:wartwood_a", "TestAdmin,Other_1", "127.0.0.1", true);
        assertTrue(f.autostarts());
        assertEquals("20261129:wartwood_a", f.autostart);
        assertEquals(Set.of("testadmin", "other_1"), f.admins);
        assertNull(f.refused);
    }

    @Test
    void noMarkerMeansNoFlags() {
        PreviewFlags f = PreviewFlags.of("true", "TestAdmin", "127.0.0.1", false);
        assertFalse(f.autostarts());
        assertTrue(f.admins.isEmpty());
        assertNotNull(f.refused);
        assertTrue(f.refused.contains(PreviewFlags.MARKER), f.refused);
    }

    @Test
    void everyAddressOrAPublicOneMeansNoFlags() {
        for (String ip : new String[] {"", "  ", null, "0.0.0.0", "192.168.1.20", "10.0.0.5", "::", "128.0.0.1", "127.0.0.256", "127.0.0.1.example"}) {
            PreviewFlags f = PreviewFlags.of("true", "TestAdmin", ip, true);
            assertFalse(f.autostarts(), "autostart allowed for " + ip);
            assertTrue(f.admins.isEmpty(), "admins allowed for " + ip);
            assertNotNull(f.refused);
        }
    }

    @Test
    void anAdminsFlagAloneIsRefusedToo() {
        PreviewFlags f = PreviewFlags.of(null, "TestAdmin", "", false);
        assertTrue(f.admins.isEmpty());
        assertNotNull(f.refused);
    }

    @Test
    void noFlagsSaysNothing() {
        PreviewFlags f = PreviewFlags.of(null, null, "", false);
        assertFalse(f.autostarts());
        assertTrue(f.admins.isEmpty());
        assertNull(f.refused);
        assertNull(PreviewFlags.of(null, " , ,x", "", false).refused, "names that aren't account names count as no flag");
    }

    @Test
    void loopbackForms() {
        for (String ip : new String[] {"127.0.0.1", "127.1.2.3", "localhost", "LOCALHOST", "::1", "[::1]", " 127.0.0.1 "}) assertTrue(PreviewFlags.loopback(ip), ip);
    }

    @Test
    void readsTheMarkerFromTheServerFolder(@TempDir Path dir) throws Exception {
        String before = System.getProperty(PreviewFlags.AUTOSTART);
        System.setProperty(PreviewFlags.AUTOSTART, "true");
        try {
            assertFalse(PreviewFlags.read("127.0.0.1", dir.toFile()).autostarts());
            Files.writeString(dir.resolve(PreviewFlags.MARKER), "test\n");
            assertTrue(PreviewFlags.read("127.0.0.1", dir.toFile()).autostarts());
            // A folder named like the marker doesn't count: it must be a file.
            File other = dir.resolve("other").toFile();
            assertTrue(new File(other, PreviewFlags.MARKER).mkdirs());
            assertFalse(PreviewFlags.read("127.0.0.1", other).autostarts());
            assertFalse(PreviewFlags.read("127.0.0.1", null).autostarts());
        } finally {
            if (before == null) System.clearProperty(PreviewFlags.AUTOSTART); else System.setProperty(PreviewFlags.AUTOSTART, before);
        }
    }
}
