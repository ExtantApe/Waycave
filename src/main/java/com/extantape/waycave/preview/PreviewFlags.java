package com.extantape.waycave.preview;

import java.io.File;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The preview's two test flags, waycave.preview.autostart and waycave.preview.admins, are system properties that build
 * the preview at start, move its admins in and give named accounts its permissions. They are for throwaway servers
 * only, so they count only when two things are both true: the server listens on a loopback address, and its folder
 * holds the marker file {@value #MARKER}, which the test suites and the preview launcher write and no live server has.
 * A flag copied onto a live start line by mistake is ignored, and the log says why.
 */
final class PreviewFlags {
    static final String MARKER = "waycave-throwaway-server";
    static final String AUTOSTART = "waycave.preview.autostart", ADMINS = "waycave.preview.admins";

    /** The autostart value, or null when it isn't set or isn't allowed. */
    final String autostart;
    /** Lower-cased account names, empty when none are set or they aren't allowed. */
    final Set<String> admins;
    /** Why the flags were ignored, or null when they weren't (or none were set). */
    final String refused;

    private PreviewFlags(String autostart, Set<String> admins, String refused) {
        this.autostart = autostart; this.admins = Set.copyOf(admins); this.refused = refused;
    }

    static PreviewFlags read(String serverIp, File serverFolder) {
        return of(System.getProperty(AUTOSTART), System.getProperty(ADMINS), serverIp, serverFolder != null && new File(serverFolder, MARKER).isFile());
    }

    static PreviewFlags of(String autostart, String adminNames, String serverIp, boolean marker) {
        Set<String> names = new LinkedHashSet<>();
        if (adminNames != null) for (String n : adminNames.split(",")) if (n.trim().matches("[A-Za-z0-9_]{3,16}")) names.add(n.trim().toLowerCase(Locale.ROOT));
        if (autostart == null && names.isEmpty()) return new PreviewFlags(null, Set.of(), null);
        String why = !loopback(serverIp) ? "the server doesn't listen on 127.0.0.1 only (server-ip is " + (serverIp == null || serverIp.isBlank() ? "empty, so every address" : serverIp) + ")"
                : !marker ? "the server folder has no " + MARKER + " file"
                : null;
        if (why != null) return new PreviewFlags(null, Set.of(), "Cave preview: ignoring the test flags " + AUTOSTART + " and " + ADMINS + ", because " + why + ". They are for throwaway test servers only.");
        return new PreviewFlags(autostart, names, null);
    }

    /** True for a loopback address only. An empty server-ip means every address, so it isn't. */
    static boolean loopback(String ip) {
        if (ip == null) return false;
        String s = ip.trim().toLowerCase(Locale.ROOT);
        return s.equals("localhost") || s.equals("::1") || s.equals("[::1]") || s.matches("127(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}");
    }

    boolean autostarts() { return autostart != null; }
}
