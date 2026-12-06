package com.extantape.waycave;

import com.extantape.waycave.preview.CavePlan;
import com.extantape.waycave.preview.CaveGen;
import com.extantape.waycave.preview.Checks;
import com.extantape.waycave.preview.Looks;
import com.extantape.waycave.preview.Palette;
import com.extantape.waycave.preview.PaletteStyle;
import com.extantape.waycave.rebuild.BoxCheck;
import com.extantape.waycave.rebuild.BoxCheck.Box;
import com.extantape.waycave.rebuild.GateSites;
import com.extantape.waycave.rebuild.LivePlan;
import com.extantape.waycave.rebuild.Preflight;
import com.extantape.waycave.rebuild.Seeded;
import com.extantape.waycave.rebuild.Snapshot;
import com.extantape.waycave.rebuild.SwapCheck;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitTask;

/**
 * /gate rebuild (K986): swaps the cave for one laid out from a seed, the way the cave preview builds it, and back.
 *
 * <ul>
 *   <li><b>dry</b> lays out the new cave, finds every gate a safe place, checks the box both caves cover and works out the
 *   backup's size. It changes no block and no file. Nothing else can be applied without one.</li>
 *   <li><b>apply</b> needs a dry run from the last 15 minutes whose box, gates.yml and cave.yml haven't changed since.
 *   It writes the backup, reads it back and checks it, records it in cave.yml, and only then places blocks. Then it
 *   checks every block and every gate on the real world. Anything that fails puts the backup back by itself.</li>
 *   <li><b>undo</b> puts the backed-up blocks, gates.yml and cave.yml back, after checking each against its checksum.</li>
 * </ul>
 *
 * Anything that can't be checked counts as a no. Nobody may be in the cave while blocks move, and nobody can go in.
 */
final class CaveRebuild implements Listener {
    /** What a step says back: whether it went ahead, its lines for chat, and facts for --json. */
    record Outcome(boolean ok, List<String> lines, Map<String, Object> facts) {
        static Outcome no(List<String> why) {
            if (why.isEmpty()) why = List.of("A check couldn't decide, so it counts as a no.");
            List<String> lines = new ArrayList<>();
            lines.add("Nothing changed.");
            lines.addAll(why);
            return new Outcome(false, lines, Map.of("problems", List.copyOf(why)));
        }
    }

    /** A dry run that passed: everything apply needs, and the fingerprint that proves nothing changed since. */
    private record DryRun(long seed, String look, CavePlan plan, String[] kinds, List<GateSites.Site> sites, Box planBox, Box union,
                          String boxSha, long backupBytes, String gatesSha, String caveSha, long at, String world) {}

    /** How long a dry run stays good for apply. */
    static final long FRESH_MS = 15 * 60 * 1000L;
    /** Most blocks placed in one tick: about two seconds for the 2 million blocks of a seeded cave on its own. */
    static final int PER_TICK = 40_000;
    /** Placing stops for the tick once it has used this long, so the other worlds keep their tick rate. */
    static final long TICK_BUDGET_NANOS = 25_000_000L;
    /** Blocks a tick under the "slow" test fault, so a bot run can stop the server partway through. */
    static final int SLOW_PER_TICK = 2_000;
    static final String AIR = "minecraft:air";
    static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final WaycavePlugin plugin;
    /** What the rebuild is doing now, in words, or null when idle. Set and read on the main thread. */
    private String phase;
    private boolean placingGates;
    private DryRun last;
    private BukkitTask task;
    private final List<Chunk> held = new ArrayList<>();
    /**
     * A put-back or undo that didn't finish, with the backup it needs. It keeps the cave closed even if cave.yml no longer
     * holds the journal (say the old cave.yml went back but reads badly), until an undo passes or the server restarts.
     */
    private Seeded.Backup stuck;
    /** The step running now, so a step that throws can still answer and keep the cave closed. Main thread only. */
    private CompletableFuture<Outcome> current;
    /** The backup of blocks that have started moving in the running step, or null before any has. */
    private Seeded.Backup moving;
    /** Players kicked because the closed cave had nowhere of their own to send them, for the log. */
    private int kicked;

    CaveRebuild(WaycavePlugin plugin) {
        this.plugin = plugin;
    }

    boolean busy() { return phase != null; }

    /** True only while the rebuild itself has the gates placed again, which generate otherwise refuses. */
    boolean placingGates() { return placingGates; }

    void stop() {
        if (task != null) task.cancel();
        release();
    }

    // --- switch ---

    /**
     * Changes the look of a rebuilt cave in one command: undo puts the old cave back, a dry run lays out the same seed in the
     * new look, and apply builds it. Each step is the same one /gate rebuild runs alone, with the same checks, so a refusal
     * anywhere stops the chain. If the dry run or apply refuses after the undo, the old cave stands, as it did before the
     * first rebuild, and the answer says so. A later undo goes back to that old cave.
     */
    CompletableFuture<Outcome> switchLook(String lookArg, Consumer<String> progress) {
        String busy = busyWith();
        if (busy != null) return done(Outcome.no(List.of("Wait for " + busy + " to finish.")));
        Cave cave = plugin.cave();
        Seeded.Cave seeded = cave.seeded();
        String look = lookArg == null ? null : lookArg.toLowerCase(java.util.Locale.ROOT);
        // Read the looks now, so a look that doesn't exist is refused before the undo. The dry run reads them again.
        if (!PaletteStyle.IN_USE.compareAndSet(false, true)) return done(Outcome.no(List.of("Wait for the cave preview to finish laying out its cave.")));
        Looks.Library library;
        try { library = plugin.readLooksHeld(); } finally { PaletteStyle.IN_USE.set(false); }
        List<String> no = new ArrayList<>(switchRefusals(seeded == null ? null : seeded.look(), look, cave.journal() != null || cave.interrupted() || stuck != null, library));
        if (!no.isEmpty()) {
            no.add("Nothing changed.");
            return done(Outcome.no(no));
        }
        long seed = seeded.seed();
        String was = seeded.look();
        progress.accept("Switching from " + was + " to " + look + ": undo, dry run, apply.");
        CompletableFuture<Outcome> out = new CompletableFuture<>();
        undo(progress).whenComplete((undone, e1) -> onMain(() -> {
            if (e1 != null || undone == null || !undone.ok()) {
                out.complete(chainStopped("The undo", undone, e1, "the " + was + " cave still stands"));
                return;
            }
            dry(seed, look).whenComplete((dried, e2) -> onMain(() -> {
                if (e2 != null || dried == null || !dried.ok()) {
                    out.complete(chainStopped("The dry run for " + look, dried, e2, "the old cave from before the first rebuild is back and open"));
                    return;
                }
                apply(progress).whenComplete((applied, e3) -> onMain(() -> {
                    if (e3 != null || applied == null || !applied.ok()) {
                        out.complete(chainStopped("The build in " + look, applied, e3, "the old cave from before the first rebuild stands"));
                        return;
                    }
                    List<String> lines = new ArrayList<>(applied.lines());
                    lines.add(0, "Switched from " + was + " to " + look + ".");
                    out.complete(new Outcome(true, lines, applied.facts()));
                }));
            }));
        }));
        return out;
    }

    /** Why a switch can't start, or an empty list. Anything unknown counts as a no. */
    static List<String> switchRefusals(String currentLook, String newLook, boolean unfinished, Looks.Library library) {
        List<String> no = new ArrayList<>();
        if (unfinished) no.add("A rebuild was cut short. Run /gate rebuild undo first.");
        else if (currentLook == null) no.add("The cave hasn't been rebuilt from a seed yet, so it has no look to switch. Its first rebuild sets one: /gate rebuild dry <seed> <look>, then /gate rebuild apply.");
        String missing = newLook == null ? null : lookProblem(newLook, library);
        if (newLook == null) {
            no.add("Name a look. " + available(library));
        } else if (missing != null) {
            no.add("The look " + newLook + " can't be used: " + missing);
        } else if (newLook.equals(currentLook)) {
            no.add("The cave is already in " + newLook + ".");
        }
        return no;
    }

    /** What a stopped switch says: which step stopped, its reasons, and what stands now. */
    static Outcome chainStopped(String step, Outcome outcome, Throwable error, String standing) {
        List<String> why = new ArrayList<>();
        why.add(step + " didn't go ahead, so the switch stopped; " + standing + ".");
        if (outcome != null) why.addAll(outcome.lines().stream().filter(l -> !l.equals("Nothing changed.")).toList());
        if (error != null) why.add("It stopped with an error: " + error.getClass().getSimpleName() + ".");
        return new Outcome(false, why, Map.of("problems", List.copyOf(why)));
    }

    /** Why a look can't be used: no such look (with what there is), or its own refusals. Null when it's there. */
    static String lookProblem(String look, Looks.Library library) {
        if (library.looks().containsKey(look)) return null;
        List<String> own = library.problems().stream().filter(p -> p.contains(": " + look + ":")).toList();
        if (!own.isEmpty()) return "its file was refused: " + String.join("; ", own);
        return "there's no look by that name. " + available(library);
    }

    static String available(Looks.Library library) {
        return library.looks().isEmpty() ? "No look could be read; see /gate look." : "Looks: " + String.join(", ", library.ids()) + ".";
    }

    // --- dry run ---

    CompletableFuture<Outcome> dry(Long seedArg, String lookArg) {
        Settings s = plugin.settings();
        long seed = seedArg != null ? seedArg : s.rebuild.seed();
        String look = lookArg != null ? lookArg : s.rebuild.look();
        String busy = busyWith();
        if (busy != null) return done(Outcome.no(List.of("Wait for " + busy + " to finish.")));
        World world = Bukkit.getWorld(s.stationWorld);
        if (world == null) return done(Outcome.no(List.of("The cave's world isn't loaded: " + s.stationWorld)));
        last = null;

        // The palette style is a set of shared statics: the preview and a rebuild take turns with them. Reading the looks
        // checks each garden through those statics too, so the read happens while holding them.
        if (!PaletteStyle.IN_USE.compareAndSet(false, true)) return done(Outcome.no(List.of("Wait for the cave preview to finish laying out its cave.")));
        // Every look, shipped and the server's own: a look that can't be read is a refusal, found before anything is laid out.
        Looks.Library library;
        try {
            library = plugin.readLooksHeld();
        } catch (RuntimeException e) {
            PaletteStyle.IN_USE.set(false);
            throw e;
        }
        Palette palette = library.looks().get(look);
        if (palette == null) {
            PaletteStyle.IN_USE.set(false);
            return done(Outcome.no(Preflight.rebuild(facts(seed, look, lookProblem(look, library), null, List.of(), null, NOT_YET_FREE, NOT_YET_SIZE))));
        }
        Map<String, Object> root = library.root();
        phase = "a rebuild dry run";

        List<GateSites.Want> wants = wants(s);
        int width = 1, height = 2;
        for (Settings.Look l : s.looks.values()) { width = Math.max(width, l.width()); height = Math.max(height, l.height()); }
        int w = width, h = height;
        boolean seal = s.rebuild.sealPassage(), arch = s.rebuild.wayportInArch();
        Map<String, Object> styleRoot = root;
        Palette chosen = palette;
        CompletableFuture<Outcome> out = new CompletableFuture<>();
        current = out;
        CompletableFuture.supplyAsync(() -> {
            PaletteStyle.use(styleRoot, look, seed);
            try {
                return layOut(seed, chosen, wants, w, h, seal, arch);
            } finally {
                PaletteStyle.reset();
            }
        }).whenComplete((layout, error) -> onMain(() -> {
            if (plugin.preview() != null) plugin.preview().restoreStyle();
            PaletteStyle.IN_USE.set(false);
            if (error != null) {
                finish(out, Outcome.no(Preflight.rebuild(facts(seed, look, null, cause(error).getMessage(), List.of(), null, NOT_YET_FREE, NOT_YET_SIZE))));
                return;
            }
            if (layout.problem() != null || !layout.siteProblems().isEmpty()) {
                finish(out, Outcome.no(Preflight.rebuild(facts(seed, look, null, layout.problem(), layout.siteProblems(), null, NOT_YET_FREE, NOT_YET_SIZE))));
                return;
            }
            checkBox(world, seed, look, layout, out);
        }, () -> PaletteStyle.IN_USE.set(false)));
        return out;
    }

    private record Layout(CavePlan plan, List<GateSites.Site> sites, String problem, List<String> siteProblems) {}

    /** Off the main thread, with the palette style set: the layout, the sealed passage and the gates' places. */
    static Layout layOut(long seed, Palette palette, List<GateSites.Want> wants, int width, int height, boolean seal, boolean wayportInArch) {
        CavePlan plan;
        try {
            plan = CaveGen.generate(seed, palette);
        } catch (RuntimeException e) {
            return new Layout(null, List.of(), e.getMessage(), List.of());
        }
        if (seal) {
            List<String> sealed = LivePlan.seal(plan);
            if (!sealed.isEmpty()) return new Layout(null, List.of(), String.join(" ", sealed), List.of());
        }
        GateSites.Result found = GateSites.find(plan, wants, width, height);
        if (!found.ok()) return new Layout(null, List.of(), null, found.refusals());
        List<GateSites.Site> sites = new ArrayList<>(found.sites());
        if (wayportInArch) {
            if (plan.gate == null) return new Layout(null, List.of(), null, List.of("The layout has no gate arch for the Wayport gate."));
            sites.add(new GateSites.Site(Gate.WAYPORT_ID, Gate.WAYPORT_ID, plan.gate[0], plan.gate[1], plan.gate[2], 'S'));
            // The arch gate is checked with the rest: it must fit, be walkable, and cut nothing off.
            List<String> together = SwapCheck.gates(plan, Checks.of(plan), sites, width, height);
            if (!together.isEmpty()) return new Layout(null, List.of(), null, together);
        }
        return new Layout(plan, List.copyOf(sites), null, List.of());
    }

    /** Every gate the new cave needs a place for: each world in the lineup, in its group, and the Wayport gate. */
    private List<GateSites.Want> wants(Settings s) {
        List<GateSites.Want> wants = new ArrayList<>();
        for (var e : plugin.station().lineup().entrySet()) {
            for (String world : e.getValue()) wants.add(new GateSites.Want("station-" + world, e.getKey()));
        }
        if (!s.rebuild.wayportInArch()) wants.add(new GateSites.Want(Gate.WAYPORT_ID, Gate.WAYPORT_ID));
        return wants;
    }

    /** Places the new cave so its spawn lands where the old cave's spawn is, then checks and reads the box. */
    private void checkBox(World world, long seed, String look, Layout layout, CompletableFuture<Outcome> out) {
        CavePlan p = layout.plan();
        Box old = oldBox();
        if (old == null) {
            finish(out, Outcome.no(append(Preflight.rebuild(facts(seed, look, null, null, List.of(), null, NOT_YET_FREE, NOT_YET_SIZE)),
                "The old cave's bounds couldn't be measured, so there's no box to back up.")));
            return;
        }
        Location oldSpawn = plugin.cave().spawn(world);
        int bx = oldSpawn.getBlockX() - p.spawn[0], by = oldSpawn.getBlockY() - p.spawn[1], bz = oldSpawn.getBlockZ() - p.spawn[2];
        Box planBox = new Box(bx, by, bz, bx + p.w - 1, by + p.h - 1, bz + p.d - 1);
        Box union = planBox.union(old);
        String[] kinds;
        try {
            kinds = normalised(p.kinds());
        } catch (IllegalArgumentException e) {
            finish(out, Outcome.no(Preflight.rebuild(facts(seed, look, null, e.getMessage(), List.of(), null, NOT_YET_FREE, NOT_YET_SIZE))));
            return;
        }
        if (union.cells() > Snapshot.MAX_CELLS || union.y0() < world.getMinHeight() || union.y1() >= world.getMaxHeight()) {
            String why = BoxCheck.check(union, old, world.getMinHeight(), world.getMaxHeight(), (x, y, z) -> null);
            finish(out, Outcome.no(Preflight.rebuild(facts(seed, look, null, null, List.of(), why, NOT_YET_FREE, NOT_YET_SIZE))));
            return;
        }
        int min = world.getMinHeight(), max = world.getMaxHeight();
        hold(world, union).thenCompose(chunks -> {
            // Block entities aren't in chunk snapshots: read them here, on the main thread, where hold completes.
            String blocksHeld = contentsRefusal(union, contents(held));
            String contents = blocksHeld != null ? blocksHeld : entityRefusal(union, entities(held));
            return CompletableFuture.supplyAsync(() -> {
                Snapshot.Reader now = reader(chunks);
                String boxProblem = BoxCheck.check(union, old, min, max, now);
                if (boxProblem == null) boxProblem = contents;
                if (boxProblem != null) return new Object[] {boxProblem};
                Snapshot snap = Snapshot.take(world.getName(), union.x0(), union.y0(), union.z0(), union.w(), union.h(), union.d(), now);
                byte[] bytes;
                try { bytes = snap.encode(); } catch (IOException e) { throw new CompletionException(e); }
                Snapshot.Reader want = expected(p, planBox, kinds);
                long changes = snap.differences(want);
                return new Object[] {null, Snapshot.sha256(bytes), (long) bytes.length, changes};
            });
        }).whenComplete((r, error) -> onMain(() -> {
            release();
            if (error != null) {
                finish(out, Outcome.no(List.of("The box couldn't be read: " + cause(error).getMessage())));
                return;
            }
            if (r[0] != null) {
                finish(out, Outcome.no(Preflight.rebuild(facts(seed, look, null, null, List.of(), (String) r[0], NOT_YET_FREE, NOT_YET_SIZE))));
                return;
            }
            long backupBytes = (long) r[2];
            String gatesSha = fileSha("gates.yml"), caveSha = fileSha("cave.yml");
            List<String> no = Preflight.rebuild(facts(seed, look, null, null, List.of(), null, free(), backupBytes));
            if (gatesSha == null || caveSha == null) no = append(no, "gates.yml or cave.yml couldn't be read for its checksum.");
            if (!no.isEmpty()) {
                finish(out, Outcome.no(no));
                return;
            }
            last = new DryRun(seed, look, p, kinds, layout.sites(), planBox, union, (String) r[1], backupBytes, gatesSha, caveSha, System.currentTimeMillis(), world.getName());
            Map<String, Object> facts = new LinkedHashMap<>();
            facts.put("seed", seed);
            facts.put("look", look);
            facts.put("box", union.toString());
            facts.put("changes", r[3]);
            facts.put("gates", layout.sites().size());
            facts.put("backup-bytes", backupBytes);
            facts.put("box-sha256", r[1]);
            List<String> lines = new ArrayList<>(List.of(
                "Rebuild dry run passed, and nothing changed: seed " + seed + " in " + look + ".",
                "The box covering both caves is " + union + " (" + union.cells() + " blocks), and " + r[3] + " of them would change.",
                "Every gate has a checked place: " + layout.sites().size() + " gates.",
                "The backup will be about " + (backupBytes / 1024) + " KB.",
                "/gate rebuild apply builds it, within " + (FRESH_MS / 60000) + " minutes, with nobody in the cave."));
            finish(out, new Outcome(true, lines, facts));
        }, this::release));
    }

    // --- apply ---

    CompletableFuture<Outcome> apply(Consumer<String> progress) {
        String busy = busyWith();
        if (busy != null) return done(Outcome.no(List.of("Wait for " + busy + " to finish.")));
        DryRun dry = last;
        if (dry == null) return done(Outcome.no(List.of("Run /gate rebuild dry first. Apply only builds a dry run that passed.")));
        if (!fresh(dry.at(), System.currentTimeMillis())) {
            last = null;
            return done(Outcome.no(List.of("The dry run is more than " + (FRESH_MS / 60000) + " minutes old. Run /gate rebuild dry again.")));
        }
        World world = Bukkit.getWorld(plugin.settings().stationWorld);
        if (world == null) return done(Outcome.no(List.of("The cave's world isn't loaded.")));
        if (!world.getName().equals(dry.world())) return done(Outcome.no(List.of("The cave's world changed since the dry run. Run /gate rebuild dry again.")));
        List<String> no = Preflight.rebuild(facts(dry.seed(), dry.look(), null, null, List.of(), null, free(), dry.backupBytes()));
        String changed = filesChanged(dry.gatesSha(), dry.caveSha(), fileSha("gates.yml"), fileSha("cave.yml"));
        if (changed != null) no = append(no, changed);
        if (!no.isEmpty()) return done(Outcome.no(no));
        last = null; // one dry run, one apply
        phase = "a cave rebuild";
        CompletableFuture<Outcome> out = new CompletableFuture<>();
        current = out;
        File folder = backupFolder();
        hold(world, dry.union()).thenCompose(chunks -> CompletableFuture.supplyAsync(() -> {
            // The box must be exactly as the dry run read it, then the backup is written, read back and checked.
            Box u = dry.union();
            Snapshot snap = Snapshot.take(world.getName(), u.x0(), u.y0(), u.z0(), u.w(), u.h(), u.d(), reader(chunks));
            try {
                String moved = boxChanged(dry.boxSha(), snap);
                if (moved != null) throw new IllegalStateException(moved);
                String snapSha = snap.write(new File(folder, "cave.snapshot"));
                String gatesSha = copy("gates.yml", folder), caveSha = copy("cave.yml", folder);
                if (filesChanged(dry.gatesSha(), dry.caveSha(), gatesSha, caveSha) != null) throw new IllegalStateException("gates.yml or cave.yml changed while the backup was written.");
                verified(new File(folder, "gates.yml"), gatesSha); // the copies, read back from disk
                verified(new File(folder, "cave.yml"), caveSha);
                syncFolder(folder);
                if (!Snapshot.load(new File(folder, "cave.snapshot"), snapSha).sameAs(snap)) throw new IllegalStateException("the backup read back differently.");
                return new Seeded.Backup(folder.getName(), snapSha, gatesSha, caveSha, u);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        })).whenComplete((backup, error) -> onMain(() -> {
            if (error != null) {
                release();
                deleteOwn(folder);
                finish(out, Outcome.no(List.of("No backup, so no block moved: " + cause(error).getMessage())));
                return;
            }
            // Someone may have come in, or something else started, while the backup was written.
            List<String> stillNo = Preflight.rebuild(facts(dry.seed(), dry.look(), null, null, List.of(), null, free(), dry.backupBytes()));
            if (!stillNo.isEmpty()) {
                release();
                deleteOwn(folder);
                finish(out, Outcome.no(stillNo));
                return;
            }
            if (!plugin.cave().startRebuild(backup)) {
                release();
                deleteOwn(folder);
                finish(out, Outcome.no(List.of("cave.yml couldn't record the backup, so no block moved.")));
                return;
            }
            moving = backup;
            progress.accept("Backup written and checked: rebuild-backups/" + folder.getName() + ". Placing blocks now.");
            plugin.getLogger().info("Cave rebuild: backup " + folder.getName() + " written and checked; placing seed " + dry.seed() + " in " + dry.look() + ".");
            swap(world, dry, backup, out, progress);
        }, () -> { release(); deleteOwn(folder); }));
        return out;
    }

    /** Places every block of the box, then checks blocks, gates and their places. Any failure puts the backup back. */
    private void swap(World world, DryRun dry, Seeded.Backup backup, CompletableFuture<Outcome> out, Consumer<String> progress) {
        Map<String, BlockData> data = new HashMap<>();
        for (String k : dry.kinds()) if (k != null) data.computeIfAbsent(k, Bukkit::createBlockData);
        data.computeIfAbsent(AIR, Bukkit::createBlockData);
        Snapshot.Reader want = expected(dry.plan(), dry.planBox(), dry.kinds());
        place(world, dry.union(), "place", (x, y, z) -> data.get(want.get(x, y, z)),
            why -> putBack(world, backup, out, List.of(why), progress), () -> verifySwap(world, dry, backup, want, out, progress));
    }

    private void verifySwap(World world, DryRun dry, Seeded.Backup backup, Snapshot.Reader want, CompletableFuture<Outcome> out, Consumer<String> progress) {
        Box u = dry.union(), b = dry.planBox();
        CavePlan p = dry.plan();
        List<Chunk> chunks = List.copyOf(held);
        Map<Long, ChunkSnapshot> snaps = snapshots(chunks);
        boolean failOnPurpose = fault("verify");
        CompletableFuture.supplyAsync(() -> {
            Snapshot.Reader actual = reader(snaps);
            List<String> problems = new ArrayList<>(SwapCheck.blocks(u.x0(), u.y0(), u.z0(), u.w(), u.h(), u.d(), want, actual));
            if (failOnPurpose) problems.add("Test fault: the block check fails on purpose.");
            if (!problems.isEmpty()) return problems;
            // Walk the real blocks, in the plan's own words where they match it.
            Checks.Grid built = (x, y, z) -> {
                if (!p.in(x, y, z) || p.isVoid(x, y, z)) return p.solidOrSelf(x, y, z);
                String real = actual.get(b.x0() + x, b.y0() + y, b.z0() + z);
                return real != null && real.equals(dry.kinds()[p.raw(x, y, z)]) ? p.get(x, y, z) : real;
            };
            int[] size = gateSize();
            problems.addAll(SwapCheck.gates(p, built, dry.sites(), size[0], size[1]));
            return problems;
        }).whenComplete((found, error) -> onMain(() -> {
            List<String> problems = error != null ? List.of("The rebuilt blocks couldn't be checked: " + cause(error).getMessage()) : found;
            if (!problems.isEmpty()) {
                putBack(world, backup, out, problems, progress);
                return;
            }
            Seeded.Cave cave = seededCave(dry, backup);
            // The journal stays until the gates pass too: until then the cave is closed and undo has its backup.
            if (!plugin.cave().recordSeeded(cave)) {
                putBack(world, backup, out, List.of("cave.yml couldn't record the new cave."), progress);
                return;
            }
            plugin.worlds().setSpawn(world, plugin.cave().spawn(world));
            progress.accept("Every block checks out. Placing the gates.");
            placingGates = true;
            plugin.station().generate(true).whenComplete((stationProblems, gError) -> onMain(() -> {
                placingGates = false;
                List<String> wrong = new ArrayList<>();
                if (gError != null) wrong.add("Placing the gates failed: " + cause(gError).getMessage());
                for (var e : cave.places().entrySet()) {
                    Gate g = plugin.store().get(e.getKey());
                    if (g == null) {
                        if (!e.getKey().equals(Gate.WAYPORT_ID)) wrong.add(e.getKey() + " wasn't placed.");
                        continue; // the Wayport gate exists only while Wayport runs
                    }
                    Seeded.Place pl = e.getValue();
                    if (g.x != pl.x() || g.y != pl.y() || g.z != pl.z() || !world.getName().equals(g.world) || g.facing != Station.faceOf(pl.facing())) {
                        wrong.add(e.getKey() + " is at " + g.x + " " + g.y + " " + g.z + ", not its checked place " + pl.x() + " " + pl.y() + " " + pl.z() + ".");
                    }
                }
                if (!wrong.isEmpty()) {
                    putBack(world, backup, out, wrong, progress);
                    return;
                }
                if (!plugin.cave().finishRebuild()) {
                    putBack(world, backup, out, List.of("cave.yml couldn't clear the rebuild journal, so the cave can't open."), progress);
                    return;
                }
                release();
                for (Player pl : world.getPlayers()) pl.teleport(plugin.cave().spawn(world));
                plugin.getLogger().info("Cave rebuild done: seed " + dry.seed() + " in " + dry.look() + ", backup " + backup.folder() + ".");
                List<String> lines = new ArrayList<>(List.of(
                    "The cave is rebuilt: seed " + dry.seed() + " in " + dry.look() + ". Every block and every gate checks out.",
                    "The backup is rebuild-backups/" + backup.folder() + ". /gate rebuild undo puts the old cave back."));
                for (String sp : stationProblems) lines.add("Note: " + sp);
                Map<String, Object> facts = new LinkedHashMap<>();
                facts.put("seed", dry.seed());
                facts.put("look", dry.look());
                facts.put("backup", backup.folder());
                facts.put("gates", cave.places().size());
                facts.put("notes", stationProblems);
                finish(out, new Outcome(true, lines, facts));
            }, () -> placingGates = false));
        }, this::release));
    }

    private Seeded.Cave seededCave(DryRun dry, Seeded.Backup backup) {
        Box b = dry.planBox();
        CavePlan p = dry.plan();
        Map<String, Seeded.Place> places = new LinkedHashMap<>();
        for (GateSites.Site s : dry.sites()) places.put(s.id(), new Seeded.Place(s.group(), b.x0() + s.x(), b.y0() + s.y(), b.z0() + s.z(), s.facing()));
        double[] spawn = {b.x0() + p.spawn[0] + 0.5, b.y0() + p.spawn[1], b.z0() + p.spawn[2] + 0.5, p.spawnYaw};
        return new Seeded.Cave(dry.seed(), dry.look(), b, spawn, places, backup);
    }

    /** After a failed swap: the same as undo, with the backup just written. */
    private void putBack(World world, Seeded.Backup backup, CompletableFuture<Outcome> out, List<String> why, Consumer<String> progress) {
        plugin.getLogger().severe("Cave rebuild failed its checks, so the old cave goes back: " + String.join(" ", why));
        progress.accept("The rebuild failed its checks, so the old cave is going back: " + String.join(" ", why));
        // The swap already moved blocks, so whatever restore says, a failure here leaves the cave half built.
        restore(world, backup, new boolean[1], gates -> null).whenComplete((restored, error) -> onMain(() -> {
            List<String> lines = new ArrayList<>();
            lines.add("The rebuild failed its checks: " + String.join(" ", why));
            if (error == null && restored.isEmpty()) {
                stuck = null;
                lines.add("The old cave, gates.yml and cave.yml were put back from the backup and check out.");
            } else {
                stuck = backup;
                lines.add("Putting the old cave back didn't finish cleanly: " + (error != null ? cause(error).getMessage() : String.join(" ", restored)));
                lines.add("The cave stays closed. Run /gate rebuild undo to try again.");
            }
            finish(out, new Outcome(false, lines, Map.of("problems", List.copyOf(why))));
        }, this::release));
    }

    // --- undo ---

    CompletableFuture<Outcome> undo(Consumer<String> progress) {
        String busy = busyWith();
        if (busy != null) return done(Outcome.no(List.of("Wait for " + busy + " to finish.")));
        Cave cave = plugin.cave();
        World world = Bukkit.getWorld(plugin.settings().stationWorld);
        Seeded.Backup backup = stuck != null ? stuck : cave.journal() != null ? cave.journal() : cave.seeded() != null ? cave.seeded().backup() : null;
        Boolean rebuilt = !cave.readable() && stuck == null ? null : backup != null;
        String backupProblem = backup == null ? null : tooOld(backup);
        if (world == null) backupProblem = "the cave's world isn't loaded";
        List<String> no = Preflight.undo(rebuilt, backupProblem, null, world == null ? null : world.getPlayers().size());
        if (!no.isEmpty()) return done(Outcome.no(no));
        phase = "a rebuild undo";
        CompletableFuture<Outcome> out = new CompletableFuture<>();
        current = out;
        progress.accept("Checking the backup, then putting the old cave back.");
        boolean[] touched = {false};
        restore(world, backup, touched, gates -> {
            // Before the first block: the journal goes into cave.yml, and the files undo will replace are kept beside the backup.
            if (cave.readable() && !cave.startUndo(backup)) return "cave.yml couldn't record the undo, so no block moved.";
            try {
                keepOnce("gates.yml", backup.folder());
                keepOnce("cave.yml", backup.folder());
            } catch (IOException e) {
                return "The files undo replaces couldn't be kept (" + e.getMessage() + "), so no block moved.";
            }
            int dropped = droppedGates(plugin.store().all().stream().map(g -> g.id).toList(), gates);
            progress.accept("Putting the old cave back now." + (dropped > 0 ? " " + dropped + (dropped == 1 ? " gate" : " gates")
                + " in today's gates.yml " + (dropped == 1 ? "isn't" : "aren't") + " in the backup's, so " + (dropped == 1 ? "it goes" : "they go") + " with it." : "")
                + " Today's gates.yml and cave.yml are kept as .pre-undo copies in the backup folder.");
            return null;
        }).whenComplete((found, error) -> onMain(() -> {
            List<String> problems = error != null ? List.of(cause(error).getMessage()) : found;
            // An undo that stopped before moving a block leaves the cave as it was; one that stopped after keeps it closed.
            if (problems.isEmpty()) stuck = null;
            else if (touched[0]) stuck = backup;
            if (!problems.isEmpty()) {
                finish(out, new Outcome(false, append(List.of("The undo didn't finish:"), String.join(" ", problems)), Map.of("problems", problems)));
                return;
            }
            finish(out, new Outcome(true, List.of("The old cave, its gates and cave.yml are back as they were before the rebuild, and every block checks out.",
                "The backup stays in rebuild-backups/" + backup.folder() + " until an admin deletes it."), Map.of("backup", backup.folder())));
        }, this::release));
        return out;
    }

    /** Why an undo is past the window rebuild.undo-days allows, or null. 0 days means always. */
    private String tooOld(Seeded.Backup backup) {
        boolean finished = plugin.cave().seeded() != null && !plugin.cave().interrupted() && stuck == null;
        return tooOld(backup.folder(), plugin.settings().rebuild.undoDays(), finished, LocalDateTime.now());
    }

    /** The undo window, on its own for tests. A cut-short rebuild (not seeded) can always be undone. */
    static String tooOld(String folder, int days, boolean seeded, LocalDateTime now) {
        if (days == 0 || !seeded) return null;
        try {
            LocalDateTime made = LocalDateTime.parse(folder.substring(0, 15), STAMP);
            if (made.isAfter(now)) return "its folder is dated in the future, so its age can't be trusted";
            if (ChronoUnit.DAYS.between(made, now) >= days) return "it's more than rebuild.undo-days (" + days + ") old";
            return null;
        } catch (RuntimeException e) {
            return "its date can't be read from its folder name";
        }
    }

    /**
     * Checks every file of the backup against its checksum, puts the blocks back, checks every block, then puts gates.yml
     * and cave.yml back and reads them again. Completes with the problems; empty means the old cave stands as it was.
     * The files are only touched once the blocks check out.
     */
    private CompletableFuture<List<String>> restore(World world, Seeded.Backup backup, boolean[] touched, java.util.function.Function<byte[], String> beforeBlocks) {
        File folder = new File(backupsRoot(), backup.folder());
        CompletableFuture<List<String>> done = new CompletableFuture<>();
        CompletableFuture.supplyAsync(() -> {
            try {
                Snapshot snap = Snapshot.load(new File(folder, "cave.snapshot"), backup.snapshotSha());
                Box b = backup.box();
                if (!snap.world.equals(world.getName()) || snap.x0 != b.x0() || snap.y0 != b.y0() || snap.z0 != b.z0() || snap.w != b.w() || snap.h != b.h() || snap.d != b.d()) {
                    throw new IOException("cave.snapshot covers a different box from the one recorded");
                }
                byte[] gates = verified(new File(folder, "gates.yml"), backup.gatesSha());
                byte[] cave = verified(new File(folder, "cave.yml"), backup.caveSha());
                return new Object[] {snap, gates, cave};
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }).whenComplete((files, error) -> onMain(() -> {
            if (error != null) {
                done.complete(List.of("The backup can't be used, so nothing changed: " + cause(error).getMessage()));
                return;
            }
            Snapshot snap = (Snapshot) files[0];
            Box b = backup.box();
            hold(world, b).whenComplete((chunks, hError) -> onMain(() -> {
                if (hError != null) {
                    done.complete(List.of("The cave's chunks couldn't be loaded: " + cause(hError).getMessage()));
                    return;
                }
                String stop = beforeBlocks.apply((byte[]) files[1]);
                if (stop != null) {
                    done.complete(List.of(stop));
                    return;
                }
                Map<String, BlockData> data = new HashMap<>();
                touched[0] = true; // from here a failure leaves blocks half put back
                moving = backup;
                place(world, b, "restore-place", (x, y, z) -> data.computeIfAbsent(snap.get(x, y, z), Bukkit::createBlockData), why -> done.complete(List.of(why)), () -> {
                    Map<Long, ChunkSnapshot> snaps = snapshots(List.copyOf(held));
                    boolean failOnPurpose = fault("putback");
                    CompletableFuture.supplyAsync(() -> snap.differences(reader(snaps)) + (failOnPurpose ? 1 : 0)).whenComplete((diff, dError) -> onMain(() -> {
                        if (dError != null || diff != 0) {
                            done.complete(List.of(dError != null ? "The put-back blocks couldn't be checked: " + cause(dError).getMessage()
                                : diff + " blocks aren't as the backup has them."));
                            return;
                        }
                        try {
                            writeBytes(new File(plugin.getDataFolder(), "gates.yml"), (byte[]) files[1]);
                            writeBytes(new File(plugin.getDataFolder(), "cave.yml"), (byte[]) files[2]);
                        } catch (IOException e) {
                            done.complete(List.of("The blocks are back, but gates.yml or cave.yml couldn't be written: " + e.getMessage()));
                            return;
                        }
                        List<String> problems = new ArrayList<>();
                        if (!plugin.cave().reload()) problems.add("The put-back cave.yml can't be read.");
                        if (!plugin.reloadStore()) problems.add("The put-back gates.yml can't be read.");
                        if (!problems.isEmpty()) stuck = backup; // closed before the phase clears, never open for a tick
                        plugin.worlds().setSpawn(world, plugin.cave().spawn(world));
                        release();
                        phase = null;
                        plugin.afterGateChange();
                        plugin.station().sync(true);
                        for (Player pl : world.getPlayers()) pl.teleport(plugin.cave().spawn(world));
                        plugin.getLogger().info("Cave rebuild undone from " + backup.folder() + (problems.isEmpty() ? "." : ": " + String.join(" ", problems)));
                        done.complete(problems);
                    }));
                });
            }));
        }));
        return done;
    }

    // --- status ---

    Outcome status() {
        Cave cave = plugin.cave();
        List<String> lines = new ArrayList<>();
        Map<String, Object> facts = new LinkedHashMap<>();
        if (phase != null) lines.add("Working on " + phase + ".");
        if (!cave.readable()) lines.add("cave.yml can't be read, so the cave isn't touched.");
        else if (cave.interrupted()) lines.add("A rebuild was cut short. The cave is closed until /gate rebuild undo puts the old one back from " + cave.journal().folder() + ".");
        else if (cave.seeded() != null) lines.add("The cave was rebuilt from seed " + cave.seeded().seed() + " in " + cave.seeded().look() + ". Its backup is " + cave.seeded().backup().folder() + ".");
        else lines.add("The cave is the original one. Nothing has been rebuilt.");
        DryRun dry = last;
        if (dry != null && System.currentTimeMillis() - dry.at() <= FRESH_MS) lines.add("A dry run for seed " + dry.seed() + " in " + dry.look() + " is ready for /gate rebuild apply.");
        facts.put("busy", phase);
        facts.put("seeded", cave.seeded() != null);
        facts.put("interrupted", cave.interrupted());
        facts.put("dry-run-ready", dry != null && System.currentTimeMillis() - dry.at() <= FRESH_MS);
        return new Outcome(true, lines, facts);
    }

    // --- guards: nobody in the cave while blocks move, or while a cut-short rebuild leaves it half built ---

    private boolean closed() {
        return closed(phase, plugin.cave().interrupted(), stuck != null, plugin.cave().readable());
    }

    /**
     * Closed while blocks move or gates go in, while a cut-short or failed rebuild leaves it half built, and while cave.yml
     * can't be read, since then nobody can tell which. A dry run moves nothing.
     */
    static boolean closed(String phase, boolean interrupted, boolean stuck, boolean caveReadable) {
        return phase != null && !phase.equals("a rebuild dry run") || interrupted || stuck || !caveReadable;
    }

    /** What a guard does with someone arriving in the cave's world. */
    enum Guard { LET_IN, SEND_AWAY, KICK }

    /**
     * The guards' one rule, on its own for tests. While closed, nobody arrives in the cave from elsewhere; someone already
     * there being moved inside it (to the spawn, say) is fine. With no other world to send them to, they're kicked.
     */
    static Guard guard(boolean closed, boolean intoCave, boolean alreadyInside, boolean somewhereElse) {
        if (!closed || !intoCave || alreadyInside) return Guard.LET_IN;
        return somewhereElse ? Guard.SEND_AWAY : Guard.KICK;
    }

    static final String CLOSED = "The Waycave is closed while it's being rebuilt. Try again in a few minutes.";
    static final String KICKED = "The Waycave is closed while it's being rebuilt, and there's no other world to start you in. Try again in a few minutes.";

    /** Whether a spot needs the cave spawn instead: someone arriving where the ground may have been rebuilt under them. */
    static boolean needsSpawn(boolean inCave, boolean spectator, boolean safe) {
        return inCave && !spectator && !safe;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        World toWorld = e.getTo().getWorld();
        boolean into = toWorld != null && toWorld.getName().equals(plugin.settings().stationWorld);
        boolean inside = e.getFrom().getWorld() == toWorld;
        if (guard(closed(), into, inside, true) != Guard.LET_IN) {
            e.setCancelled(true); // cancelling needs nowhere else to go
            e.getPlayer().sendMessage(CLOSED);
            return;
        }
        // Arriving from another world at a remembered spot: that ground may have been rebuilt since, so check it.
        if (!inside && needsSpawn(into, e.getPlayer().getGameMode() == GameMode.SPECTATOR, SafeSpots.safeToStand(e.getTo()))) {
            e.setTo(plugin.cave().spawn(toWorld));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        boolean in = p.getWorld().getName().equals(plugin.settings().stationWorld);
        Location away = outside(p);
        switch (guard(closed(), in, false, away != null)) {
            case SEND_AWAY -> {
                p.teleport(away);
                p.sendMessage("The Waycave is closed while it's being rebuilt, so you start outside it.");
            }
            case KICK -> kickSoon(p);
            case LET_IN -> {
                if (needsSpawn(in, p.getGameMode() == GameMode.SPECTATOR, SafeSpots.safeToStand(p.getLocation()))) {
                    p.teleport(plugin.cave().spawn(p.getWorld())); // the ground they logged out on isn't safe to stand on now
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        World to = e.getRespawnLocation().getWorld();
        boolean into = to != null && to.getName().equals(plugin.settings().stationWorld);
        Location away = outside(e.getPlayer());
        switch (guard(closed(), into, false, away != null)) {
            case SEND_AWAY -> e.setRespawnLocation(away);
            case KICK -> kickSoon(e.getPlayer());
            case LET_IN -> { }
        }
    }

    /** Kicks on the next tick, which join and respawn allow, with a message saying why. Logs a count, never a name. */
    private void kickSoon(Player p) {
        kicked++;
        plugin.getLogger().warning("Cave rebuild: a player would have started in the closed cave with nowhere of their own to go, so they were kicked (" + kicked + " so far).");
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) p.kick(net.kyori.adventure.text.Component.text(KICKED));
        });
    }

    /**
     * Where the closed cave sends someone: their own respawn point (bed or anchor) when it's outside the cave, else the
     * server's main world, where everyone starts. Never some other world they may not belong to. Null means kick.
     */
    private Location outside(Player p) {
        Location own = p.getRespawnLocation();
        World main = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().getFirst();
        return outside(plugin.settings().stationWorld, own, main == null ? null : main.getSpawnLocation());
    }

    /** The choice outside(Player) makes, on its own for tests. */
    static Location outside(String caveWorld, Location ownRespawn, Location mainSpawn) {
        if (ownRespawn != null && ownRespawn.getWorld() != null && !ownRespawn.getWorld().getName().equals(caveWorld)) return ownRespawn;
        if (mainSpawn != null && mainSpawn.getWorld() != null && !mainSpawn.getWorld().getName().equals(caveWorld)) return mainSpawn;
        return null;
    }

    // --- the checks apply makes against its dry run, on their own for tests ---

    /** A dry run is good for FRESH_MS. A clock that went backwards can't vouch for it, so that's stale too. */
    static boolean fresh(long at, long now) {
        return now >= at && now - at <= FRESH_MS;
    }

    /** Why gates.yml or cave.yml no longer match the dry run, or null when both do. An unreadable file counts as changed. */
    static String filesChanged(String dryGates, String dryCave, String gatesNow, String caveNow) {
        if (gatesNow == null || caveNow == null) return "gates.yml or cave.yml can't be read for its checksum. Run /gate rebuild dry again.";
        if (!dryGates.equals(gatesNow) || !dryCave.equals(caveNow)) return "gates.yml or cave.yml changed since the dry run. Run /gate rebuild dry again.";
        return null;
    }

    /** Why the box no longer matches what the dry run read, or null when every block is as it was. */
    static String boxChanged(String drySha, Snapshot now) {
        try {
            if (Snapshot.sha256(now.encode()).equals(drySha)) return null;
        } catch (IOException | RuntimeException e) {
            return "the box couldn't be fingerprinted (" + e.getMessage() + "). Run /gate rebuild dry again.";
        }
        return "blocks in the box changed since the dry run. Run /gate rebuild dry again.";
    }

    /** A block with contents (a chest, a sign) in the box, by its id and place. */
    record Contents(String kind, int x, int y, int z) {}

    /** The most block-with-contents places a refusal names before it counts the rest. */
    static final int NAMED = 8;

    /**
     * Why the box can't be backed up because blocks in it hold contents, or null when none do. The snapshot keeps block
     * states only, so a chest's items or a sign's words would be lost on apply and on undo. That's a refusal by default.
     */
    static String contentsRefusal(Box box, List<Contents> found) {
        List<String> named = new ArrayList<>();
        int count = 0;
        for (Contents c : found) {
            if (!box.contains(c.x(), c.y(), c.z())) continue;
            count++;
            if (named.size() < NAMED) named.add(c.kind().replace("minecraft:", "") + " at " + c.x() + " " + c.y() + " " + c.z());
        }
        if (count == 0) return null;
        String list = String.join(", ", named) + (count > named.size() ? ", and " + (count - named.size()) + " more" : "");
        return "The box holds " + count + (count == 1 ? " block" : " blocks") + " with contents, which the backup can't keep: " + list
            + ". Move or break " + (count == 1 ? "it" : "them") + " first.";
    }

    /**
     * An entity in the box, with what decides whether losing it matters. kept is true for pets, leashed or named mobs,
     * item frames, paintings, armor stands, minecarts and boats, and any mob that never despawns on its own.
     */
    record Found(String kind, int x, int y, int z, boolean kept) {}

    /**
     * Why the box can't be rebuilt because entities in it would be lost, or null when none would. The backup keeps blocks
     * only, so a pet, an item frame or an armor stand in the box would be gone after apply and after undo. Players,
     * Waycave's own signs and mobs that despawn by themselves don't count.
     */
    static String entityRefusal(Box box, List<Found> found) {
        List<String> named = new ArrayList<>();
        int count = 0;
        for (Found f : found) {
            if (!f.kept() || !box.contains(f.x(), f.y(), f.z())) continue;
            count++;
            if (named.size() < NAMED) named.add(f.kind().replace("minecraft:", "") + " at " + f.x() + " " + f.y() + " " + f.z());
        }
        if (count == 0) return null;
        String list = String.join(", ", named) + (count > named.size() ? ", and " + (count - named.size()) + " more" : "");
        return "The box holds " + count + (count == 1 ? " entity" : " entities") + " the backup can't keep: " + list
            + ". Move or remove " + (count == 1 ? "it" : "them") + " first.";
    }

    /** Whether losing an entity in the rebuild matters, from its facts, on its own for tests. */
    static boolean kept(boolean player, boolean ours, boolean persistent, boolean living, boolean despawns, boolean named, boolean leashed, boolean tamed) {
        if (player || ours || !persistent) return false; // a player walks out; Waycave's own and unsaved entities come back by themselves
        if (!living) return true; // item frames, paintings, armor stands, boats, minecarts
        return !despawns || named || leashed || tamed;
    }

    /** Every entity in these chunks, with whether it would be missed. Main thread only. */
    private static List<Found> entities(List<Chunk> chunks) {
        List<Found> out = new ArrayList<>();
        for (Chunk c : chunks) {
            for (org.bukkit.entity.Entity e : c.getEntities()) {
                boolean transient_ = e instanceof org.bukkit.entity.Item || e instanceof org.bukkit.entity.ExperienceOrb
                    || e instanceof org.bukkit.entity.Projectile || e instanceof org.bukkit.entity.FallingBlock
                    || e instanceof org.bukkit.entity.TNTPrimed || e instanceof org.bukkit.entity.AreaEffectCloud
                    || e instanceof org.bukkit.entity.LightningStrike;
                boolean ours = e.getScoreboardTags().stream().anyMatch(t -> t.startsWith("waycave"));
                boolean living = e instanceof org.bukkit.entity.LivingEntity && !(e instanceof org.bukkit.entity.ArmorStand);
                org.bukkit.entity.LivingEntity le = living ? (org.bukkit.entity.LivingEntity) e : null;
                boolean keep = !transient_ && kept(e instanceof Player, ours, e.isPersistent(), living,
                    le != null && le.getRemoveWhenFarAway(), e.customName() != null, le != null && le.isLeashed(),
                    e instanceof org.bukkit.entity.Tameable t && t.isTamed());
                Location l = e.getLocation();
                out.add(new Found(e.getType().getKey().toString(), l.getBlockX(), l.getBlockY(), l.getBlockZ(), keep));
            }
        }
        return out;
    }

    // --- test faults: only the bot suites can make a step fail on purpose ---

    /** The system property the test-only DenyHook plugin sets from its hookfault command. */
    static final String FAULT_PROPERTY = "waycave.test.rebuild-fault";
    /** The test-only plugin that must be running for a fault to count. It's built from test/hook and never shipped. */
    static final String TEST_PLUGIN = "DenyHook";

    /**
     * Whether a test asked this step to fail. It needs both the property and the test-only plugin, so no config file,
     * permission or command in a shipped jar can reach it. Each fault fires once, except "slow", which lasts.
     */
    private boolean fault(String step) {
        if (!Bukkit.getPluginManager().isPluginEnabled(TEST_PLUGIN)) return false;
        String set = System.getProperty(FAULT_PROPERTY);
        List<String> left = new ArrayList<>(faults(set));
        if (!left.contains(step)) return false;
        if (!step.equals("slow")) {
            left.remove(step);
            if (left.isEmpty()) System.clearProperty(FAULT_PROPERTY);
            else System.setProperty(FAULT_PROPERTY, String.join(",", left));
        }
        plugin.getLogger().warning("Cave rebuild: test fault " + step + " (only the test-only " + TEST_PLUGIN + " plugin can set this).");
        return true;
    }

    /** The steps a fault property names: comma-separated, blanks ignored. */
    static List<String> faults(String property) {
        if (property == null || property.isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (String p : property.split(",")) if (!p.isBlank()) out.add(p.trim());
        return out;
    }

    // --- helpers ---

    /** Other work that changes the cave or shares the layout code, or null when none. */
    private String busyWith() {
        if (phase != null) return phase;
        if (plugin.preview() != null && plugin.preview().busy()) return "the cave preview build";
        if (plugin.clearView() != null && plugin.clearView().busy()) return "a clearview";
        if (plugin.station().generating()) return "the gates being placed";
        return null;
    }

    private Preflight.Facts facts(long seed, String look, String lookProblem, String layoutProblem, List<String> siteProblems, String boxProblem, Long free, Long backupBytes) {
        Cave cave = plugin.cave();
        World world = Bukkit.getWorld(plugin.settings().stationWorld);
        boolean built = cave.exists() && !cave.needsBuild() && !cave.built().isEmpty() && !cave.interrupted();
        String busy = phase == null ? busyWith() : busyOtherThanMe();
        return new Preflight.Facts(seed, look, lookProblem, cave.readable(), plugin.storeReadable(), built,
            cave.readable() ? cave.seeded() != null || cave.interrupted() : null, busy, world == null ? null : world.getPlayers().size(),
            layoutProblem, siteProblems, boxProblem, free, backupBytes);
    }

    /** Early refusals stop before the disk is measured; these stand in for it there, and never reach a yes. */
    private static final Long NOT_YET_FREE = Long.MAX_VALUE / 4, NOT_YET_SIZE = 1L;

    private String busyOtherThanMe() {
        if (plugin.preview() != null && plugin.preview().busy()) return "the cave preview build";
        if (plugin.clearView() != null && plugin.clearView().busy()) return "a clearview";
        if (plugin.station().generating()) return "the gates being placed";
        return null;
    }

    /** The old cave's bounds in the world, or null when there's no built cave to measure. */
    private Box oldBox() {
        Cave cave = plugin.cave();
        if (!cave.exists() || cave.shape() == null) return null;
        CaveShape s = cave.shape();
        int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
        for (int x = s.minX; x < s.minX + s.width; x++) for (int z = s.minZ; z < s.minZ + s.depth; z++) {
            if (!s.open(x, z)) continue;
            lowest = Math.min(lowest, s.floorAt(x, z));
            highest = Math.max(highest, s.topAt(x, z));
        }
        if (lowest == Integer.MAX_VALUE) return null;
        return BoxCheck.oldCave(cave.originX(), cave.originY(), cave.originZ(), s.minX, s.minZ, s.width, s.depth, lowest, highest, 2);
    }

    private int[] gateSize() {
        int width = 1, height = 2;
        for (Settings.Look l : plugin.settings().looks.values()) { width = Math.max(width, l.width()); height = Math.max(height, l.height()); }
        return new int[] {width, height};
    }

    /** Each plan kind as the game writes it back, so the real blocks can be compared; index 0 (void) is air. */
    static String[] normalised(List<String> kinds) {
        String[] out = new String[kinds.size()];
        out[0] = AIR;
        for (int i = 1; i < kinds.size(); i++) {
            try {
                out[i] = Bukkit.createBlockData(kinds.get(i)).getAsString();
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("the game refuses the block " + kinds.get(i));
            }
        }
        return out;
    }

    /** What each block of the box should be after the swap: the plan inside its box, air everywhere else. */
    static Snapshot.Reader expected(CavePlan p, Box planBox, String[] kinds) {
        return (x, y, z) -> {
            if (!planBox.contains(x, y, z)) return AIR;
            return kinds[p.raw(x - planBox.x0(), y - planBox.y0(), z - planBox.z0())];
        };
    }

    private interface Target { BlockData at(int x, int y, int z); }

    /**
     * Places a box of blocks, a batch a tick, physics off, then runs then. Chunks must be held. If a tick throws, the
     * timer stops there and failed gets the reason once, so a bad block can't fail again every tick.
     */
    private void place(World world, Box b, String step, Target target, Consumer<String> failed, Runnable then) {
        long total = b.cells();
        long[] at = {0};
        boolean throwOnPurpose = fault(step);
        int perTick = fault("slow") ? SLOW_PER_TICK : PER_TICK;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            boolean doneNow;
            try {
                if (throwOnPurpose && at[0] > 0) throw new IllegalStateException("test fault: placing stops on purpose after " + at[0] + " blocks");
                int budget = perTick;
                long stopAt = System.nanoTime() + TICK_BUDGET_NANOS;
                while (budget-- > 0 && at[0] < total && ((budget & 1023) != 0 || System.nanoTime() < stopAt)) {
                    long i = at[0]++;
                    int x = b.x0() + (int) (i % b.w()), z = b.z0() + (int) ((i / b.w()) % b.d()), y = b.y0() + (int) (i / ((long) b.w() * b.d()));
                    Block block = world.getBlockAt(x, y, z);
                    BlockData want = target.at(x, y, z);
                    if (want == null) throw new IllegalStateException("no block to place at " + x + " " + y + " " + z);
                    if (!block.getBlockData().equals(want)) block.setBlockData(want, false);
                }
                doneNow = at[0] >= total;
            } catch (RuntimeException e) {
                stopTask();
                plugin.getLogger().log(Level.SEVERE, "Cave rebuild: placing blocks failed", e);
                failed.accept("Placing blocks failed: " + e.getMessage());
                return;
            }
            if (doneNow) {
                stopTask();
                try {
                    then.run();
                } catch (RuntimeException e) {
                    plugin.getLogger().log(Level.SEVERE, "Cave rebuild: the step after placing failed", e);
                    failed.accept("The step after placing failed: " + e.getMessage());
                }
            }
        }, 1L, 1L);
    }

    private void stopTask() {
        if (task != null) task.cancel();
        task = null;
    }

    /** Loads every chunk of a box and keeps it loaded, with a ticket, until {@link #release}. */
    private CompletableFuture<Map<Long, ChunkSnapshot>> hold(World world, Box b) {
        List<CompletableFuture<Chunk>> loads = new ArrayList<>();
        for (int cx = b.x0() >> 4; cx <= b.x1() >> 4; cx++) for (int cz = b.z0() >> 4; cz <= b.z1() >> 4; cz++) loads.add(world.getChunkAtAsync(cx, cz, true));
        CompletableFuture<Map<Long, ChunkSnapshot>> out = new CompletableFuture<>();
        CompletableFuture.allOf(loads.toArray(new CompletableFuture[0])).whenComplete((v, error) -> onMain(() -> {
            if (error != null) {
                out.completeExceptionally(cause(error));
                return;
            }
            for (CompletableFuture<Chunk> load : loads) {
                Chunk c = load.getNow(null);
                // addPluginChunkTicket is false when this plugin already holds the chunk, as apply does when it puts the backup back.
                if (c == null || !c.addPluginChunkTicket(plugin) && !c.getPluginChunkTickets().contains(plugin)) {
                    out.completeExceptionally(new IllegalStateException("a chunk of the box couldn't be held loaded"));
                    return;
                }
                if (held.stream().noneMatch(h -> h.getX() == c.getX() && h.getZ() == c.getZ())) held.add(c);
            }
            out.complete(snapshots(held));
        }, () -> out.completeExceptionally(new IllegalStateException("the plugin stopped"))));
        return out;
    }

    /** Every block entity in these chunks: chests, signs, barrels and the like. Main thread only. */
    private static List<Contents> contents(List<Chunk> chunks) {
        List<Contents> out = new ArrayList<>();
        for (Chunk c : chunks) {
            for (org.bukkit.block.BlockState st : c.getTileEntities()) out.add(new Contents(st.getType().getKey().toString(), st.getX(), st.getY(), st.getZ()));
        }
        return out;
    }

    private void release() {
        for (Chunk c : held) c.removePluginChunkTicket(plugin);
        held.clear();
    }

    private static Map<Long, ChunkSnapshot> snapshots(List<Chunk> chunks) {
        Map<Long, ChunkSnapshot> out = new HashMap<>();
        for (Chunk c : chunks) out.put(key(c.getX(), c.getZ()), c.getChunkSnapshot(false, false, false));
        return out;
    }

    private static long key(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xffffffffL); }

    /** Reads blocks from chunk snapshots, off the main thread. Null outside them. */
    static Snapshot.Reader reader(Map<Long, ChunkSnapshot> chunks) {
        return (x, y, z) -> {
            ChunkSnapshot c = chunks.get(key(x >> 4, z >> 4));
            return c == null ? null : c.getBlockData(x & 15, y, z & 15).getAsString();
        };
    }

    private File backupsRoot() { return new File(plugin.getDataFolder(), "rebuild-backups"); }

    private File backupFolder() {
        String stamp = LocalDateTime.now().format(STAMP);
        File f = new File(backupsRoot(), stamp);
        for (int n = 2; f.exists(); n++) f = new File(backupsRoot(), stamp + "-" + n);
        return f;
    }

    /** Copies a data file into the backup folder, flushed to disk. Returns its SHA-256. */
    private String copy(String name, File folder) throws IOException {
        byte[] bytes = Files.readAllBytes(new File(plugin.getDataFolder(), name).toPath());
        Files.createDirectories(folder.toPath());
        try (FileOutputStream out = new FileOutputStream(new File(folder, name))) {
            out.write(bytes);
            out.getFD().sync();
        }
        return Snapshot.sha256(bytes);
    }

    private static byte[] verified(File f, String sha) throws IOException {
        if (!f.isFile()) throw new IOException(f.getName() + " is missing from the backup");
        byte[] bytes = Files.readAllBytes(f.toPath());
        if (!Snapshot.sha256(bytes).equals(sha)) throw new IOException(f.getName() + " has changed since it was backed up (checksum differs)");
        return bytes;
    }

    private static void writeBytes(File target, byte[] bytes) throws IOException {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(bytes);
                out.getFD().sync();
            }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.deleteIfExists(tmp.toPath()); // only the .tmp this call wrote
            throw e;
        }
        syncFolder(target.getParentFile());
    }

    /** Flushes a folder's entries to disk, so a file just written or moved there survives a power cut. Best effort where the OS can't. */
    static void syncFolder(File folder) {
        try (java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(folder.toPath(), java.nio.file.StandardOpenOption.READ)) {
            ch.force(true);
        } catch (IOException | UnsupportedOperationException ignored) {
            // Some systems can't open a folder for sync; the files themselves were synced.
        }
    }

    /**
     * Before undo replaces a data file, keeps today's copy as name.pre-undo in the backup folder, read back and checked.
     * A copy kept by an earlier, cut-short undo stays, since today's file may be half put back by then.
     */
    private void keepOnce(String name, String backupFolder) throws IOException {
        File folder = new File(backupsRoot(), backupFolder);
        File kept = new File(folder, name + ".pre-undo");
        if (kept.isFile()) return;
        byte[] bytes = Files.readAllBytes(new File(plugin.getDataFolder(), name).toPath());
        writeBytes(kept, bytes);
        verified(kept, Snapshot.sha256(bytes));
    }

    /** How many of today's gates aren't in the backup's gates.yml, so undo drops them. An unreadable backup file counts none. */
    static int droppedGates(java.util.Collection<String> now, byte[] backupGates) {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(new String(backupGates, java.nio.charset.StandardCharsets.UTF_8));
        } catch (org.bukkit.configuration.InvalidConfigurationException e) {
            return 0;
        }
        org.bukkit.configuration.ConfigurationSection gates = y.getConfigurationSection("gates");
        java.util.Set<String> kept = gates == null ? java.util.Set.of() : gates.getKeys(false);
        int dropped = 0;
        for (String id : now) if (!kept.contains(id)) dropped++;
        return dropped;
    }

    /** Deletes a backup folder this rebuild made and never used: only the files it writes there, then the folder. */
    private void deleteOwn(File folder) {
        for (String name : new String[] {"cave.snapshot", "cave.snapshot.tmp", "gates.yml", "cave.yml"}) {
            try { Files.deleteIfExists(new File(folder, name).toPath()); } catch (IOException ignored) { /* reported below */ }
        }
        if (folder.exists() && !folder.delete()) plugin.getLogger().warning("Couldn't remove the unused backup folder " + folder.getName());
    }

    private String fileSha(String name) {
        try {
            return Snapshot.sha256(Files.readAllBytes(new File(plugin.getDataFolder(), name).toPath()));
        } catch (IOException e) {
            return null;
        }
    }

    private Long free() {
        File root = backupsRoot();
        File probe = root.exists() ? root : plugin.getDataFolder();
        long usable = probe.getUsableSpace();
        return usable > 0 ? usable : null;
    }

    private void finish(CompletableFuture<Outcome> out, Outcome o) {
        phase = null;
        if (out == current) {
            current = null;
            moving = null;
        }
        release();
        if (!o.ok()) plugin.getLogger().info("Cave rebuild: " + String.join(" ", o.lines()));
        out.complete(o);
    }

    private static <T> CompletableFuture<T> done(T value) { return CompletableFuture.completedFuture(value); }

    private static List<String> append(List<String> list, String more) {
        List<String> out = new ArrayList<>(list);
        out.add(more);
        return out;
    }

    private static Throwable cause(Throwable t) {
        while ((t instanceof CompletionException || t instanceof java.util.concurrent.ExecutionException) && t.getCause() != null) t = t.getCause();
        return t;
    }

    /** Runs on the main thread. If the plugin has stopped, nothing runs: a cut-short rebuild is found at the next start. */
    private void onMain(Runnable r) {
        onMain(r, () -> {});
    }

    /** Runs on the main thread, or runs ifStopped when the plugin has stopped and can't schedule. */
    private void onMain(Runnable r, Runnable ifStopped) {
        if (!plugin.isEnabled()) {
            ifStopped.run();
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                r.run();
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Cave rebuild step failed", e);
                failStep(e);
            }
        });
    }

    /**
     * A step threw where no code expected it. The running command still gets an answer, and if blocks had started to
     * move, the cave stays closed with their backup on record, for /gate rebuild undo.
     */
    private void failStep(RuntimeException e) {
        stopTask();
        placingGates = false;
        CompletableFuture<Outcome> out = current;
        boolean moved = moving != null;
        if (moved) stuck = moving;
        if (out == null || out.isDone()) {
            phase = null;
            release();
            return;
        }
        finish(out, Outcome.no(moved
            ? List.of("The rebuild stopped on an error: " + e + ". Blocks had started to move, so the cave stays closed. Run /gate rebuild undo.")
            : List.of("The rebuild stopped on an error before any block moved: " + e + ". Nothing changed.")));
    }
}
