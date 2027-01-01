package com.extantape.waycave.preview;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * The cave preview: a throwaway test cavern in worlds of its own, so the owner can walk the new cave in a real client.
 * It never touches the real Waycave world, cave.yml or gates.yml. Worlds: waycave_preview (the cave and the palette
 * gallery) and waycave_preview_meadow (a made-up world with the gate's other end).
 *
 * The hidden passage follows the side-crevice rule: a player without access is shown fallen rock in the crevice and
 * can't pass; anyone with access walks through, and is hidden from players without access once out of their sight.
 * The server also checks where players are, not only how they got there: anyone without access found on the hidden
 * side, however they got there, is moved back to the cave's start. If the access check can't answer, the answer is no.
 */
public final class CavePreview implements Listener, BasicCommand {
    public static final String CAVE = "waycave_preview", MEADOW = "waycave_preview_meadow";
    public static final String ADMIN = "waycave.preview", PASSAGE = "waycave.preview.passage";
    static final int OX = -88, OY = 0, OZ = -62, GZ = 400;
    static final int MEADOW_Y = 65;
    static final long DEFAULT_SEED = 20261129L;

    final JavaPlugin plugin;
    final Logger log;
    private final PreviewFlags flags;
    private final BiFunction<Player, World, GameMode> enforcedMode;
    private boolean loggedRefusal;
    final NamespacedKey tag;
    Map<String, Palette> palettes = Map.of();
    /** The whole palettes.yml as last read, for each palette's garden:, sig: and gates: style (round 8). */
    Map<String, Object> paletteRoot = Map.of();
    boolean particles = true, sounds = true;
    CavePlan plan, gallery;
    long seed = DEFAULT_SEED;
    String paletteId;
    volatile boolean ready, building;
    BukkitTask guardTask, lifeTask, rockTask, buildTask;
    final Map<UUID, Long> cooldown = new HashMap<>();
    final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
    final Set<String> hiddenPairs = new HashSet<>();
    final Set<UUID> shownRockfall = new HashSet<>();
    final Set<String> admins = new HashSet<>();
    /** On a player who was put in adventure mode for a visit: the gamemode they had before it. */
    final NamespacedKey modeKey;
    /** Set only by an allowed autostart flag, on a throwaway server. */
    boolean autostart;
    final Random random = new Random();
    final List<double[]> drips = new ArrayList<>(), glows = new ArrayList<>(), water = new ArrayList<>();
    int breathTick;

    private final RunePreview rune;

    private CavePreview(JavaPlugin plugin, PreviewFlags flags, BiFunction<Player, World, GameMode> enforcedMode) {
        this.plugin = plugin;
        this.rune = new RunePreview(plugin);
        this.log = plugin.getLogger();
        this.flags = flags;
        this.enforcedMode = enforcedMode;
        this.tag = new NamespacedKey(plugin, "cave_preview");
        this.modeKey = new NamespacedKey(plugin, "cave_preview_mode");
    }

    /** Called from onEnable. Does nothing to any world unless the preview is asked for, by command or at start. */
    public static CavePreview start(JavaPlugin plugin, BiFunction<Player, World, GameMode> enforcedMode) {
        PreviewFlags flags = PreviewFlags.read(Bukkit.getIp(), plugin.getDataFolder().getAbsoluteFile().getParentFile().getParentFile());
        CavePreview p = new CavePreview(plugin, flags, enforcedMode);
        plugin.getServer().getPluginManager().registerEvents(p, plugin);
        p.admins.addAll(flags.admins);
        p.autostart = flags.autostarts();
        File saved = new File(plugin.getDataFolder(), "preview.yml");
        boolean savedFile = saved.isFile();
        if (flags.shouldResume(savedFile)) Bukkit.getScheduler().runTask(plugin, () -> p.resume(flags.autostart, saved));
        else if (savedFile || flags.refused != null) p.logRefusal(savedFile);
        return p;
    }

    private void logRefusal(boolean savedFile) {
        if (loggedRefusal) return;
        loggedRefusal = true;
        if (flags.refused != null) log.warning(flags.refused + (savedFile ? " The saved preview stays closed too." : ""));
        else if (savedFile) log.warning("Cave preview: leaving the saved preview closed because " + flags.deniedReason + ".");
        else log.warning("Cave preview: disabled because " + flags.deniedReason + ".");
    }

    public void stop() {
        rune.remove();
        for (BukkitTask t : new BukkitTask[] {guardTask, lifeTask, rockTask, buildTask}) if (t != null) t.cancel();
        for (Player pl : Bukkit.getOnlinePlayers()) for (Player other : Bukkit.getOnlinePlayers()) pl.showPlayer(plugin, other);
    }

    void resume(String auto, File saved) {
        if (!loadPalettes(null)) return;
        long s = DEFAULT_SEED;
        String pal = palettes.keySet().iterator().next();
        boolean built = false;
        if (saved.isFile()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(saved);
            s = y.getLong("seed", s); pal = y.getString("palette", pal); built = y.getBoolean("built", false);
        }
        if (auto != null && !auto.isBlank() && !auto.equals("true")) {
            String[] parts = auto.split(":");
            try { s = Long.parseLong(parts[0]); } catch (NumberFormatException e) { log.warning("Cave preview: autostart seed isn't a number: " + parts[0]); }
            if (parts.length > 1) pal = parts[1];
        }
        boolean wanted = auto != null;
        if (!palettes.containsKey(pal)) { log.warning("Cave preview: no palette " + pal + "; using " + palettes.keySet().iterator().next()); pal = palettes.keySet().iterator().next(); }
        if (!ensureWorlds()) return;
        if (built && worldsHave(s, pal)) {
            try { prepare(s, pal); finish(false); log.info("Cave preview: reopened the saved build, seed " + s + ", palette " + pal + "."); }
            catch (IllegalStateException e) { log.warning("Cave preview: the saved build's layout no longer passes its checks, so the preview stays closed: " + e.getMessage()); }
        }
        else if (wanted) build(Bukkit.getConsoleSender(), s, pal);
    }

    boolean worldsHave(long s, String pal) {
        File saved = new File(plugin.getDataFolder(), "preview.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(saved);
        return y.getBoolean("built", false) && y.getLong("seed") == s && pal.equals(y.getString("palette"));
    }

    /** Reads every look, shipped and the server's own in the palettes folder, the same way the look command does. */
    boolean loadPalettes(CommandSender to) {
        File f = new File(plugin.getDataFolder(), "palettes.yml");
        if (!f.isFile()) plugin.saveResource("palettes.yml", false);
        Looks.Library library = Looks.load(plugin.getDataFolder());
        palettes = library.looks();
        paletteRoot = library.root();
        particles = !Boolean.FALSE.equals(paletteRoot.get("ambient-particles"));
        sounds = !Boolean.FALSE.equals(paletteRoot.get("ambient-sounds"));
        for (String pr : library.problems()) { log.warning("Cave preview: " + pr); if (to != null) to.sendMessage("Palette refused: " + pr); }
        if (palettes.isEmpty()) { log.warning("Cave preview: no usable palette, so no preview."); return false; }
        return true;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Worlds and building

    static final class Void extends ChunkGenerator {
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }

    static final class Meadow extends ChunkGenerator {
        @Override public void generateNoise(WorldInfo info, Random r, int cx, int cz, ChunkData d) {
            d.setRegion(0, info.getMinHeight(), 0, 16, info.getMinHeight() + 1, 16, org.bukkit.Material.BEDROCK);
            d.setRegion(0, info.getMinHeight() + 1, 0, 16, MEADOW_Y - 4, 16, org.bukkit.Material.STONE);
            d.setRegion(0, MEADOW_Y - 4, 0, 16, MEADOW_Y - 1, 16, org.bukkit.Material.DIRT);
            d.setRegion(0, MEADOW_Y - 1, 0, 16, MEADOW_Y, 16, org.bukkit.Material.GRASS_BLOCK);
        }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }

    World cave() { return Bukkit.getWorld(CAVE); }

    World meadow() { return Bukkit.getWorld(MEADOW); }

    static final String FOREIGN_HINT = "another plugin, usually Multiverse after an mv import, loads the preview worlds with its own settings. "
            + "Run mv remove " + CAVE + " and mv remove " + MEADOW + " (this only forgets them), then restart.";

    /**
     * Makes the preview worlds, or checks the loaded ones are the preview's own. A world another plugin loaded (Multiverse
     * loads any world in its worlds.yml before Waycave starts) has that plugin's generator, gamemode and access rules,
     * and new ground there would be ordinary terrain, so the preview stays closed and the log says how to fix it.
     */
    boolean ensureWorlds() {
        String foreign = foreign(CAVE, cave() != null, cave() == null ? null : cave().getGenerator(), Void.class);
        if (foreign == null) foreign = foreign(MEADOW, meadow() != null, meadow() == null ? null : meadow().getGenerator(), Meadow.class);
        if (foreign != null) { log.warning("Cave preview: " + foreign + " The preview stays closed: " + FOREIGN_HINT); return false; }
        if (cave() == null) Bukkit.createWorld(new WorldCreator(CAVE).generator(new Void()).environment(World.Environment.NORMAL).generateStructures(false));
        if (meadow() == null) Bukkit.createWorld(new WorldCreator(MEADOW).generator(new Meadow()).environment(World.Environment.NORMAL).generateStructures(false));
        for (World w : new World[] {cave(), meadow()}) {
            w.setDifficulty(Difficulty.PEACEFUL);
            w.setGameRule(GameRules.SPAWN_MOBS, false);
            w.setGameRule(GameRules.SPAWN_MONSTERS, false);
            w.setGameRule(GameRules.SPAWN_PATROLS, false);
            w.setGameRule(GameRules.SPAWN_PHANTOMS, false);
            w.setGameRule(GameRules.SPAWN_WANDERING_TRADERS, false);
            w.setGameRule(GameRules.SPAWN_WARDENS, false);
            w.setGameRule(GameRules.RANDOM_TICK_SPEED, 0);
            w.setGameRule(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
            w.setGameRule(GameRules.MOB_GRIEFING, false);
            w.setGameRule(GameRules.ADVANCE_WEATHER, false);
            w.setGameRule(GameRules.ADVANCE_TIME, false);
            w.setTime(6000);
        }
        return true;
    }

    /**
     * Null when the world isn't loaded yet (the preview makes it) or is loaded with the preview's own generator; otherwise
     * what's wrong, in a sentence. A loaded world with no generator at all counts as foreign too.
     */
    static String foreign(String name, boolean loaded, ChunkGenerator loadedWith, Class<? extends ChunkGenerator> ours) {
        if (!loaded) return null;
        if (loadedWith != null && ours.isInstance(loadedWith)) return null;
        return "the world " + name + " was already loaded by something else, with " + (loadedWith == null ? "no generator" : "the generator " + loadedWith.getClass().getName()) + ".";
    }

    /** A laid-out cave and gallery, made off the main thread. */
    record Prepared(CavePlan plan, CavePlan gallery) {}

    /** Lays out the cave and gallery. Throws when no layout for the seed passes its walk, light and safety checks. */
    static Prepared compute(long s, Palette chosen, List<Palette> all) {
        return new Prepared(CaveGen.generate(s, chosen), Gallery.generate(s, all));
    }

    void prepare(long s, String pal) {
        if (!PaletteStyle.IN_USE.compareAndSet(false, true)) throw new IllegalStateException("a live cave rebuild is laying out its cave");
        try {
            PaletteStyle.use(paletteRoot, pal, s);
            apply(s, pal, compute(s, palettes.get(pal), new ArrayList<>(palettes.values())));
        } finally {
            PaletteStyle.IN_USE.set(false);
        }
    }

    /** Whether the preview is laying out or placing a build now. */
    public boolean busy() { return building; }

    /** Puts this preview's palette style back, after a live cave rebuild laid out its own with the shared statics. */
    public void restoreStyle() {
        if (paletteId != null) PaletteStyle.use(paletteRoot, paletteId, seed);
        else PaletteStyle.reset();
    }

    void apply(long s, String pal, Prepared r) {
        seed = s; paletteId = pal;
        plan = r.plan();
        gallery = r.gallery();
        drips.clear(); glows.clear(); water.clear();
        for (int x = 0; x < plan.w; x++) for (int y = 0; y < plan.h; y++) for (int z = 0; z < plan.d; z++) {
            String b = plan.get(x, y, z);
            if (b.contains("thickness=tip") || b.startsWith("minecraft:cave_vines[") || b.startsWith("minecraft:weeping_vines[")) drips.add(new double[] {OX + x + 0.5, OY + y, OZ + z + 0.5});
            else if (Blocks.glow(b) > 0 && !b.startsWith("minecraft:light")) glows.add(new double[] {OX + x + 0.5, OY + y + 0.5, OZ + z + 0.5});
            else if (b.equals(Blocks.WATER)) water.add(new double[] {OX + x + 0.5, OY + y + 0.9, OZ + z + 0.5});
        }
    }

    /**
     * Lays the cave out off the main thread, then builds it. A seed whose layout fails its checks builds nothing and
     * leaves the preview as it was.
     */
    void build(CommandSender by, long s, String pal) {
        if (building) { by.sendMessage("The preview is already being built."); return; }
        if (occupied()) { by.sendMessage(OCCUPIED); return; }
        if (!PaletteStyle.IN_USE.compareAndSet(false, true)) { by.sendMessage("Nothing was built: a live cave rebuild is laying out its cave. Try again in a minute."); return; }
        building = true;
        Palette chosen = palettes.get(pal);
        List<Palette> all = new ArrayList<>(palettes.values());
        by.sendMessage("Laying out seed " + s + " in " + pal + " and checking every walk. This takes a few seconds.");
        // The palette's garden, signature and gate style are shared statics, set here before the layout starts. Only one
        // build runs at a time (building), so nothing else changes them while it lays out.
        PaletteStyle.use(paletteRoot, pal, s);
        java.util.concurrent.CompletableFuture.supplyAsync(() -> compute(s, chosen, all)).whenComplete((r, err) -> {
            PaletteStyle.IN_USE.set(false);
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (err != null) {
                    building = false;
                    Throwable why = err instanceof java.util.concurrent.CompletionException && err.getCause() != null ? err.getCause() : err;
                    log.warning("Cave preview: nothing built for seed " + s + ", palette " + pal + ": " + why.getMessage());
                    by.sendMessage("Nothing was built, and the preview is as it was: " + why.getMessage());
                    return;
                }
                place(by, s, pal, r);
            });
        });
    }

    static final String OCCUPIED = "Nothing was built: someone is inside the preview. Everyone leaves it first, so no one has the ground rebuilt under them.";

    /** A rebuild moves the ground, so it waits until the preview worlds are empty. */
    boolean occupied() {
        for (Player p : Bukkit.getOnlinePlayers()) if (preview(p.getWorld())) return true;
        return false;
    }

    /** The game's block data for each kind in a plan; throws naming the first block the game refuses. */
    static Map<Short, BlockData> blockData(List<String> kinds) {
        Map<Short, BlockData> out = new HashMap<>();
        for (short i = 1; i < kinds.size(); i++) {
            try { out.put(i, Bukkit.createBlockData(kinds.get(i))); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException("the game refuses the block " + kinds.get(i)); }
        }
        return out;
    }

    void place(CommandSender by, long s, String pal, Prepared prepared) {
        // The layout takes a few seconds, so someone may have walked in since the command.
        if (occupied()) { building = false; by.sendMessage(OCCUPIED); return; }
        // Every block is read before anything changes, so a block the game refuses leaves the preview as it was.
        Map<Short, BlockData> data, gdata;
        try {
            data = blockData(prepared.plan().kinds());
            gdata = blockData(prepared.gallery().kinds());
        } catch (IllegalArgumentException e) {
            building = false;
            log.warning("Cave preview: nothing built for seed " + s + ", palette " + pal + ": " + e.getMessage());
            by.sendMessage("Nothing was built, and the preview is as it was: " + e.getMessage());
            return;
        }
        ready = false;
        if (!ensureWorlds()) { building = false; by.sendMessage("Nothing was built: " + FOREIGN_HINT); return; }
        apply(s, pal, prepared);
        clearDisplays();
        World w = cave();
        BlockData air = Bukkit.createBlockData("minecraft:air");
        long cells = (long) plan.w * plan.h * plan.d, gcells = (long) gallery.w * gallery.h * gallery.d;
        long started = System.currentTimeMillis();
        by.sendMessage("Building the cave preview: seed " + s + ", palette " + pal + ". This takes about a minute.");
        log.info("Cave preview: building seed " + s + ", palette " + pal);
        final long[] at = {0};
        buildTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int budget = 60000;
            while (budget-- > 0 && at[0] < cells + gcells) {
                long i = at[0]++;
                CavePlan p = i < cells ? plan : gallery;
                long j = i < cells ? i : i - cells;
                int x = (int) (j % p.w), z = (int) ((j / p.w) % p.d), y = (int) (j / ((long) p.w * p.d));
                int wz = (p == plan ? OZ : GZ) + z;
                Block b = w.getBlockAt(OX + x, OY + y, wz);
                short k = p.raw(x, y, z);
                if (k == 0) { if (!b.getType().isAir()) b.setBlockData(air, false); }
                else b.setBlockData((p == plan ? data : gdata).get(k), false);
            }
            if (at[0] >= cells + gcells) {
                buildTask.cancel();
                buildMeadowGate();
                YamlConfiguration y = new YamlConfiguration();
                y.set("seed", s); y.set("palette", pal); y.set("built", true);
                y.setComments("seed", List.of("The cave preview's last build. Delete this file and the two waycave_preview worlds to remove the preview."));
                try { y.save(new File(plugin.getDataFolder(), "preview.yml")); } catch (IOException e) { log.warning("Cave preview: can't save preview.yml: " + e.getMessage()); }
                building = false;
                finish(true);
                // Anyone who got in while the blocks were being placed starts again on finished ground.
                for (Player p : Bukkit.getOnlinePlayers()) if (preview(p.getWorld())) p.teleport(startIn(p.getWorld()));
                String done = "Cave preview built in " + (System.currentTimeMillis() - started) / 1000 + " s: seed " + s + ", palette " + pal + ", " + plan.facts;
                log.info(done);
                if (by instanceof Player pl && pl.isOnline()) pl.sendMessage("Cave preview built. /cavepreview tp takes you in.");
            }
        }, 1, 1);
    }

    void buildMeadowGate() {
        World m = meadow();
        GateDesign.Blueprint bp = blueprint();
        BlockData air = Bukkit.createBlockData("minecraft:air");
        for (int a = GateDesign.A0; a <= GateDesign.A1; a++) for (int v = GateDesign.V0; v <= GateDesign.V1; v++)
            for (int d = GateDesign.D0; d <= GateDesign.D1; d++) m.getBlockAt(a, MEADOW_Y + v, d).setBlockData(air, false);
        for (GateDesign.Part p : bp.parts()) m.getBlockAt(p.a(), MEADOW_Y + p.v(), p.d()).setBlockData(Bukkit.createBlockData(p.data()), false);
    }

    /** The gate both ends share: a look's own gate when its palettes.yml entry names one, as CaveGen builds it in the cave. */
    GateDesign.Blueprint blueprint() {
        GateDesign.Signature sig = GateDesign.OVERRIDE != null ? GateDesign.OVERRIDE : GateDesign.deal(seed, List.of("meadow")).get("meadow");
        return GateDesign.build(sig);
    }

    /** After a build or on start: labels, gate glass, spawn points, and the guards. */
    void finish(boolean fresh) {
        clearDisplays();
        World w = cave(), m = meadow();
        displays.clear();
        for (CavePlan.Label l : plan.labels) displays.add(new Shown(new Location(w, OX + l.x(), OY + l.y(), OZ + l.z()), l.text()));
        for (CavePlan.Label l : gallery.labels) displays.add(new Shown(new Location(w, OX + l.x(), OY + l.y(), GZ + l.z()), l.text()));
        displays.add(new Shown(new Location(m, 0.5, MEADOW_Y + GateDesign.LABEL_V, 0.5), "<gold>Into the Waycave"));
        displays.add(new Shown(new Location(w, OX + plan.gate[0], OY + plan.gate[1], OZ + plan.gate[2]), null));
        displays.add(new Shown(new Location(m, 0, MEADOW_Y, 0), null));
        for (Shown d : displays) if (d.at.isChunkLoaded()) d.show();
        w.setSpawnLocation(caveSpawn());
        m.setSpawnLocation(new Location(m, 0.5, MEADOW_Y, 3.5));
        ready = true;
        startTasks();
        if (autostart)
            for (Player p : Bukkit.getOnlinePlayers()) if (visits(p) && !preview(p.getWorld())) p.teleport(caveSpawn());
    }

    /** The test-only autostart flag moves preview admins and nobody else. */
    boolean visits(Player p) { return p.hasPermission(ADMIN); }

    /** Where someone already in a preview world is put back to. */
    Location startIn(World w) { return CAVE.equals(w.getName()) && plan != null ? caveSpawn() : w.getSpawnLocation(); }

    /**
     * Labels and gate glass aren't saved with the world (so an old one can never linger); they are put back whenever their
     * chunk loads. text is null for a gate's glass.
     */
    final List<Shown> displays = new ArrayList<>();

    final class Shown {
        final Location at; final String text; Entity entity;
        Shown(Location at, String text) { this.at = at; this.text = text; }
        void show() {
            if (entity != null && entity.isValid()) return;
            entity = text == null ? glass(at) : label(at, text);
        }
    }

    @EventHandler
    public void onChunkLoad(org.bukkit.event.world.ChunkLoadEvent e) {
        if (!ready || !preview(e.getWorld())) return;
        int cx = e.getChunk().getX(), cz = e.getChunk().getZ();
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Shown d : displays)
                if (d.at.getWorld().equals(e.getWorld()) && d.at.getBlockX() >> 4 == cx && d.at.getBlockZ() >> 4 == cz && d.at.isChunkLoaded()) d.show();
        });
    }

    void clearDisplays() {
        for (World w : new World[] {cave(), meadow()}) if (w != null)
            for (Entity e : w.getEntities()) if (e.getPersistentDataContainer().has(tag)) e.remove();
    }

    Entity label(Location at, String text) {
        return at.getWorld().spawn(at, TextDisplay.class, d -> {
            d.text(MiniMessage.miniMessage().deserialize(text));
            d.setBillboard(Display.Billboard.CENTER);
            d.setShadowed(true);
            d.setSeeThrough(false);
            d.setBackgroundColor(Color.fromARGB(0xBF, 0, 0, 0));
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setLineWidth(240);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setPersistent(false);
            d.getPersistentDataContainer().set(tag, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
        });
    }

    /** The tinted glass in a gate's opening, the same at both ends. at is the gate's centre block on its floor row. */
    Entity glass(Location at) {
        GateDesign.Glass g = blueprint().glass();
        Location base = at.clone().add(0.5 + g.a0(), g.v0(), 0.5 - g.thick() / 2);
        return at.getWorld().spawn(base, BlockDisplay.class, d -> {
            d.setBlock(Bukkit.createBlockData(g.data()));
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f((float) (g.a1() - g.a0()), (float) (g.v1() - g.v0()), (float) g.thick()), new AxisAngle4f()));
            d.setBrightness(new Display.Brightness(12, 15));
            d.setPersistent(false);
            d.getPersistentDataContainer().set(tag, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
        });
    }

    Location caveSpawn() {
        return new Location(cave(), OX + plan.spawn[0] + 0.5, OY + plan.spawn[1], OZ + plan.spawn[2] + 0.5, plan.spawnYaw, 0);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Access, the rockfall, hiding and the position check

    /** Fails closed: an error or a missing player is no. */
    boolean hasAccess(Player p) {
        try { return p != null && p.isOnline() && p.hasPermission(PASSAGE); } catch (Throwable t) { return false; }
    }

    int[] cell(Location l) { return new int[] {l.getBlockX() - OX, l.getBlockY() - OY, l.getBlockZ() - OZ}; }

    /** On the hidden side: anywhere from the rockfall on, whatever the height, inside the plan's area and a margin. */
    boolean onHiddenSide(Location l) {
        if (plan == null || l.getWorld() == null || !l.getWorld().getName().equals(CAVE)) return false;
        int[] c = cell(l);
        if (c[2] < -16 || c[2] >= plan.d + 16 || c[0] >= plan.w + 16) return false;
        return plan.isProtected(c[0], c[1], c[2]);
    }

    boolean inNiche(Location l) {
        int[] c = cell(l);
        return l.getWorld() != null && l.getWorld().getName().equals(CAVE) && plan.inNiche(c[0], c[1], c[2]);
    }

    void startTasks() {
        if (guardTask != null) guardTask.cancel();
        if (lifeTask != null) lifeTask.cancel();
        if (rockTask != null) rockTask.cancel();
        guardTask = Bukkit.getScheduler().runTaskTimer(plugin, this::guard, 2, 2);
        rockTask = Bukkit.getScheduler().runTaskTimer(plugin, this::rockfall, 5, 10);
        lifeTask = Bukkit.getScheduler().runTaskTimer(plugin, this::life, 20, 10);
    }

    void guard() {
        if (!ready) return;
        World w = cave();
        List<Player> in = new ArrayList<>(w.getPlayers());
        for (Player p : in) {
            if (!hasAccess(p) && onHiddenSide(p.getLocation())) {
                log.info("Cave preview: " + p.getName() + " was on the hidden side without access; moved to the start.");
                p.teleport(caveSpawn());
            }
        }
        // Hide a player with access from a player without it once they turn out of sight into the crevice.
        Set<String> now = new HashSet<>();
        for (Player a : in) {
            if (!hasAccess(a)) continue;
            Location la = a.getLocation();
            boolean hidden = onHiddenSide(la), niche = inNiche(la);
            if (!hidden && !niche) continue;
            for (Player v : in) {
                if (v == a || hasAccess(v)) continue;
                if (hidden || !sees(v, a)) now.add(v.getUniqueId() + ">" + a.getUniqueId());
            }
        }
        for (String k : now) if (hiddenPairs.add(k)) pair(k, true);
        for (String k : new ArrayList<>(hiddenPairs)) if (!now.contains(k)) { hiddenPairs.remove(k); pair(k, false); }
    }

    void pair(String k, boolean hide) {
        String[] ids = k.split(">");
        Player v = Bukkit.getPlayer(UUID.fromString(ids[0])), a = Bukkit.getPlayer(UUID.fromString(ids[1]));
        if (v == null || a == null) return;
        if (hide) v.hidePlayer(plugin, a); else v.showPlayer(plugin, a);
    }

    /** True when the viewer has a clear line from their eyes to the other's eyes or feet through real blocks. */
    boolean sees(Player v, Player a) {
        Location eye = v.getEyeLocation();
        for (Location target : new Location[] {a.getEyeLocation(), a.getLocation().add(0, 0.2, 0)}) {
            Vector dir = target.toVector().subtract(eye.toVector());
            double dist = dir.length();
            if (dist < 0.01) return true;
            RayTraceResult r = v.getWorld().rayTraceBlocks(eye, dir.normalize(), dist, FluidCollisionMode.NEVER, true);
            if (r == null) return true;
        }
        return false;
    }

    /** Players without access are shown fallen rock across the crevice; players with access see it open. */
    void rockfall() {
        if (!ready) return;
        World w = cave();
        Location mouth = new Location(w, OX + plan.protectedFromX, OY + plan.rockfallTop, OZ + plan.rockfall.get(0)[1]);
        for (Player p : w.getPlayers()) {
            boolean near = p.getLocation().distanceSquared(mouth) < 96 * 96;
            boolean access = hasAccess(p);
            if (!access && near) { sendRockfall(p, true); shownRockfall.add(p.getUniqueId()); }
            else if (shownRockfall.remove(p.getUniqueId())) sendRockfall(p, false);
        }
    }

    void sendRockfall(Player p, boolean rock) {
        World w = cave();
        for (int[] c : plan.rockfall) for (int y = plan.rockfallTop - CaveGen.HEAD + 1; y <= plan.rockfallTop; y++) {
            Location l = new Location(w, OX + c[0], OY + y, OZ + c[1]);
            String shown = plan.rockfallAt(c[0], y, c[1]);
            if (shown == null) continue;
            p.sendBlockChange(l, rock ? Bukkit.createBlockData(shown) : l.getBlock().getBlockData());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!flags.allowed() && preview(e.getTo().getWorld()) && !preview(e.getFrom().getWorld())) {
            e.setCancelled(true);
            return;
        }
        // Closed while its blocks are being placed, whatever command or plugin is doing the teleporting.
        if (building && !ready) {
            if (preview(e.getTo().getWorld()) && !preview(e.getFrom().getWorld())) {
                e.setCancelled(true);
                e.getPlayer().sendMessage("The cave preview is being built. Try again in a minute.");
            }
            return;
        }
        if (!ready || !onHiddenSide(e.getTo())) return;
        if (!hasAccess(e.getPlayer())) {
            e.setCancelled(true);
            log.info("Cave preview: refused a teleport onto the hidden side for " + e.getPlayer().getName() + " (" + e.getCause() + ").");
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Gates

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!ready) return;
        Location to = e.getTo();
        if (to.getBlockX() == e.getFrom().getBlockX() && to.getBlockY() == e.getFrom().getBlockY() && to.getBlockZ() == e.getFrom().getBlockZ()) return;
        String world = to.getWorld().getName();
        Player p = e.getPlayer();
        int gx, gy, gz;
        if (world.equals(CAVE)) { gx = OX + plan.gate[0]; gy = OY + plan.gate[1]; gz = OZ + plan.gate[2]; }
        else if (world.equals(MEADOW)) { gx = 0; gy = MEADOW_Y; gz = 0; }
        else return;
        if (!GateDesign.inOpening(to.getBlockX() - gx, to.getBlockY() - gy, to.getBlockZ() - gz)) return;
        long now = System.currentTimeMillis();
        if (cooldown.getOrDefault(p.getUniqueId(), 0L) > now) return;
        cooldown.put(p.getUniqueId(), now + 3000);
        if (world.equals(CAVE)) {
            p.teleport(new Location(meadow(), 0.5, MEADOW_Y, 3.5, 0, 0));
            p.showTitle(Title.title(MiniMessage.miniMessage().deserialize("<green>Meadow"), Component.empty()));
        } else {
            p.teleport(new Location(cave(), OX + plan.gate[0] + 0.5, OY + plan.gate[1], OZ + plan.gate[2] + 3.5, 0, 0));
            p.showTitle(Title.title(MiniMessage.miniMessage().deserialize("<white>Waycave"), Component.empty()));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (admins.contains(p.getName().toLowerCase(Locale.ROOT))) {
            PermissionAttachment a = p.addAttachment(plugin);
            a.setPermission(ADMIN, true);
            a.setPermission(PASSAGE, true);
            attachments.put(p.getUniqueId(), a);
        }
        if (preview(p.getWorld())) {
            // The ground may have been rebuilt while they were away, so they never come back where they left. With no
            // finished preview to put them in, they go to the server's first world.
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && preview(p.getWorld())) p.teleport(ready ? startIn(p.getWorld()) : Bukkit.getWorlds().get(0).getSpawnLocation());
            });
        } else if (ready && autostart && visits(p)) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) p.teleport(caveSpawn()); }, 10);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) fitMode(p); }, 2);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent e) { fitMode(e.getPlayer()); }

    /**
     * The preview worlds aren't Multiverse's, so nothing there sets a gamemode, and a visitor would keep whatever their
     * last world gave them, creative included. Anyone without the preview permission is put in adventure mode for the
     * visit. On leaving, the destination's enforced mode takes priority. Preview admins keep their mode in the preview.
     */
    void fitMode(Player p) {
        World destination = p.getWorld();
        boolean in = preview(destination);
        var data = p.getPersistentDataContainer();
        GameMode saved = modeNamed(data.get(modeKey, org.bukkit.persistence.PersistentDataType.STRING));
        GameMode destinationMode = !in && saved != null ? enforcedMode.apply(p, destination) : null;
        GameMode to = fit(in, visits(p), p.getGameMode(), saved, destinationMode);
        // Keeps the latest mode they were given on purpose, so a /gamemode during the visit is what they leave with.
        if (in && to != null) data.set(modeKey, org.bukkit.persistence.PersistentDataType.STRING, p.getGameMode().name());
        if (!in) data.remove(modeKey);
        if (to == null) return;
        if (p.getGameMode() != to) p.setGameMode(to);
    }

    /** The gamemode someone should be put in now, or null to leave theirs as it is. */
    static GameMode fit(boolean inPreview, boolean admin, GameMode now, GameMode saved, GameMode destinationMode) {
        if (inPreview) return admin || now == GameMode.ADVENTURE ? null : GameMode.ADVENTURE;
        return saved != null && now == GameMode.ADVENTURE ? gamemodeOnLeave(saved, destinationMode) : null;
    }

    static GameMode gamemodeOnLeave(GameMode saved, GameMode destinationMode) {
        if (destinationMode != null) return destinationMode;
        return saved == GameMode.CREATIVE || saved == GameMode.SPECTATOR ? GameMode.ADVENTURE : saved;
    }

    static GameMode modeNamed(String name) {
        if (name == null) return null;
        try { return GameMode.valueOf(name); } catch (IllegalArgumentException e) { return null; }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        // Undo every hide involving them now, while both players can still be looked up, so none can outlast this visit.
        for (String k : new ArrayList<>(hiddenPairs)) if (k.contains(id.toString())) { hiddenPairs.remove(k); pair(k, false); }
        shownRockfall.remove(id);
        cooldown.remove(id);
        PermissionAttachment a = attachments.remove(id);
        if (a != null) try { e.getPlayer().removeAttachment(a); } catch (IllegalArgumentException ignored) { }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Keeping the preview worlds still: no creatures, no block changes

    static boolean preview(World w) { return w != null && (w.getName().equals(CAVE) || w.getName().equals(MEADOW)); }

    /** Nothing hurts a player here, so a visit can't end in a death, a grave or lost things. /kill still works. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !preview(p.getWorld()) || e.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        e.setCancelled(true);
        if (e.getCause() != EntityDamageEvent.DamageCause.VOID) return;
        // Cancelling alone would leave them falling for good. Move them on the next tick, outside the damage call, and
        // only if they are still in the preview by then.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && preview(p.getWorld())) { p.setFallDistance(0); p.teleport(startIn(p.getWorld())); }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSpawn(CreatureSpawnEvent e) { if (preview(e.getLocation().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST) public void onBreak(BlockBreakEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onPlace(BlockPlaceEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onEmpty(PlayerBucketEmptyEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onFill(PlayerBucketFillEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onFlow(BlockFromToEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onPhysics(BlockPhysicsEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onGrow(BlockGrowEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onSpread(BlockSpreadEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onForm(BlockFormEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onFade(BlockFadeEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onChange(EntityChangeBlockEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onExplode(EntityExplodeEvent e) { if (preview(e.getLocation().getWorld())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void onBlockExplode(BlockExplodeEvent e) { if (preview(e.getBlock().getWorld())) e.setCancelled(true); }

    // ---------------------------------------------------------------------------------------------------------------
    // A cave that feels alive: drips, motes, slow glows and soft sounds near players, within a small budget

    static final Map<String, Particle> PARTICLES = Map.ofEntries(
        Map.entry("falling_water", Particle.FALLING_WATER), Map.entry("dripping_water", Particle.DRIPPING_WATER),
        Map.entry("falling_dripstone_water", Particle.FALLING_DRIPSTONE_WATER), Map.entry("spore_blossom_air", Particle.SPORE_BLOSSOM_AIR),
        Map.entry("falling_spore_blossom", Particle.FALLING_SPORE_BLOSSOM), Map.entry("end_rod", Particle.END_ROD), Map.entry("glow", Particle.GLOW),
        Map.entry("white_ash", Particle.WHITE_ASH), Map.entry("mycelium", Particle.MYCELIUM), Map.entry("warped_spore", Particle.WARPED_SPORE),
        Map.entry("crimson_spore", Particle.CRIMSON_SPORE), Map.entry("reverse_portal", Particle.REVERSE_PORTAL),
        Map.entry("falling_obsidian_tear", Particle.FALLING_OBSIDIAN_TEAR));

    void life() {
        if (!ready) return;
        World w = cave();
        Palette pal = palettes.get(paletteId);
        breathTick++;
        if (breathTick % 2 == 0) breathe(w);
        for (Player p : w.getPlayers()) {
            Location l = p.getLocation();
            if (l.getBlockZ() >= GZ - 20) continue; // the gallery stays still
            if (particles && !pal.particles().isEmpty()) {
                for (int i = 0; i < 3; i++) {
                    String name = pal.particles().get(random.nextInt(pal.particles().size()));
                    Particle kind = PARTICLES.get(name);
                    if (kind == null) continue;
                    double[] at = name.startsWith("falling") || name.startsWith("dripping") ? near(drips, l, 20) : near(glows, l, 16);
                    if (at == null) continue;
                    Location spot = new Location(w, at[0] + random.nextGaussian() * (name.startsWith("falling") ? 0.05 : 1.5), at[1] - (name.startsWith("falling") ? 0.1 : 0), at[2] + random.nextGaussian() * (name.startsWith("falling") ? 0.05 : 1.5));
                    if (inClearZone(spot)) continue;
                    p.spawnParticle(kind, spot, 1, 0, 0, 0, 0);
                }
            }
            if (sounds && !pal.sounds().isEmpty() && random.nextInt(10) == 0) {
                String name = pal.sounds().get(random.nextInt(pal.sounds().size()));
                double[] at = name.equals("trickle") || name.equals("bubble") ? near(water, l, 24) : name.equals("drip") ? near(drips, l, 20) : near(glows, l, 20);
                if (at != null) {
                    NamespacedKey key = NamespacedKey.minecraft(Palette.SAFE_SOUNDS.get(name));
                    if (Registry.SOUNDS.get(key) != null)
                        p.playSound(new Location(w, at[0], at[1], at[2]), Palette.SAFE_SOUNDS.get(name), SoundCategory.AMBIENT, 0.25f + random.nextFloat() * 0.15f, 0.8f + random.nextFloat() * 0.4f);
                }
            }
        }
    }

    /** Glows that swell and fade over about half a minute, one light level a second at most. Never flashing. */
    void breathe(World w) {
        if (w.getPlayers().isEmpty()) return;
        long t = breathTick / 2;
        for (int i = 0; i < plan.breathe.size(); i++) {
            int[] b = plan.breathe.get(i);
            Location at = new Location(w, OX + b[0], OY + b[1], OZ + b[2]);
            boolean anyone = false;
            for (Player p : w.getPlayers()) if (p.getLocation().distanceSquared(at) < 48 * 48) { anyone = true; break; }
            if (!anyone) continue;
            double period = 24 + (i * 7) % 13, phase = i * 1.7;
            int level = 4 + (int) Math.round(6 * (0.5 + 0.5 * Math.sin(2 * Math.PI * t / period + phase)));
            Block blk = at.getBlock();
            String want = "minecraft:light[level=" + level + ",waterlogged=false]";
            if (blk.getType().isAir() || blk.getType() == org.bukkit.Material.LIGHT) {
                if (!blk.getBlockData().getAsString().equals(want)) blk.setBlockData(Bukkit.createBlockData(want), false);
            }
        }
    }

    double[] near(List<double[]> list, Location l, double r) {
        if (list.isEmpty()) return null;
        for (int tries = 0; tries < 12; tries++) {
            double[] c = list.get(random.nextInt(list.size()));
            double dx = c[0] - l.getX(), dy = c[1] - l.getY(), dz = c[2] - l.getZ();
            if (dx * dx + dy * dy + dz * dz < r * r) return c;
        }
        return null;
    }

    boolean inClearZone(Location l) {
        int[] c = cell(l);
        for (int[] b : plan.clearZones) if (c[0] >= b[0] && c[0] <= b[3] && c[2] >= b[2] && c[2] <= b[5] && c[1] >= b[1] - 1) return true;
        return false;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The command

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        CommandSender s = source.getSender();
        if (!(s instanceof org.bukkit.command.ConsoleCommandSender) && !s.hasPermission(ADMIN)) { s.sendMessage("You can't use the cave preview."); return; }
        if (!flags.allowed()) {
            logRefusal(false);
            s.sendMessage("To enable the cave preview, create the " + PreviewFlags.MARKER + " file in the server folder, set server-ip to a loopback address such as 127.0.0.1, and restart the server.");
            return;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "build" -> {
                if (!loadPalettes(s)) { s.sendMessage("No usable palette in palettes.yml."); return; }
                long sd = seed;
                String pal = paletteId != null ? paletteId : palettes.keySet().iterator().next();
                for (int i = 1; i < args.length; i++) {
                    if (args[i].matches("-?\\d+")) sd = Long.parseLong(args[i]);
                    else if (palettes.containsKey(args[i])) pal = args[i];
                    else { s.sendMessage("Not a seed or palette: " + args[i] + ". Palettes: " + String.join(", ", palettes.keySet())); return; }
                }
                build(s, sd, pal);
            }
            case "tp", "gallery", "meadow" -> {
                if (!(s instanceof Player p)) { s.sendMessage("Only players can go there."); return; }
                if (!ready) { s.sendMessage("The preview isn't built yet: /cavepreview build"); return; }
                if (sub.equals("tp")) p.teleport(caveSpawn());
                else if (sub.equals("meadow")) p.teleport(new Location(meadow(), 0.5, MEADOW_Y, 5.5, 180, 0));
                else p.teleport(new Location(cave(), OX + gallery.spawn[0] + 0.5, OY + gallery.spawn[1], GZ + gallery.spawn[2] + 0.5, gallery.spawnYaw, 0));
            }
            case "access" -> {
                if (args.length < 3) { s.sendMessage("/cavepreview access <player> on|off"); return; }
                Player p = Bukkit.getPlayerExact(args[1]);
                if (p == null) { s.sendMessage("No player " + args[1] + " online."); return; }
                PermissionAttachment a = attachments.computeIfAbsent(p.getUniqueId(), id -> p.addAttachment(plugin));
                a.setPermission(PASSAGE, args[2].equalsIgnoreCase("on"));
                p.recalculatePermissions();
                s.sendMessage(p.getName() + (args[2].equalsIgnoreCase("on") ? " can now use the hidden passage." : " now sees the crevice as a dead end."));
                log.info("Cave preview: passage access for " + p.getName() + " set " + args[2].toLowerCase(Locale.ROOT));
            }
            case "rune" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("off")) { rune.remove(); s.sendMessage("Rune ring removed."); return; }
                if (args.length > 1 && args[1].equalsIgnoreCase("calm")) {
                    rune.setCalm(args.length < 3 || !args[2].equalsIgnoreCase("off"));
                    s.sendMessage(rune.calm() ? "Rune ring: particles off." : "Rune ring: particles on.");
                    return;
                }
                if (!(s instanceof Player p)) { s.sendMessage("Only players can place it."); return; }
                Location at = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(14));
                at.setY(p.getLocation().getY());
                rune.place(at, args.length > 1 ? args[1] : "moon");
                s.sendMessage("Rune ring placed 14 blocks ahead, look '" + (args.length > 1 ? args[1] : "moon") + "'. Walk toward it. Looks: moon, ember, moss. /cavepreview rune calm | off");
            }
            case "palettes" -> {
                loadPalettes(s);
                for (Palette p : palettes.values()) s.sendMessage(p.id() + ": " + p.label());
            }
            case "check" -> check(s);
            case "where" -> {
                if (!ready) { s.sendMessage("PREVIEW-WHERE {\"ready\":false}"); return; }
                int[] n = plan.niche.get(0), r = plan.rockfall.get(0);
                s.sendMessage("PREVIEW-WHERE {\"ready\":true,\"origin\":[" + OX + "," + OY + "," + OZ + "],\"spawn\":" + arr(plan.spawn) + ",\"gate\":" + arr(plan.gate)
                    + ",\"mouth\":" + arr(plan.targets.get("passage mouth")) + ",\"chamberTwo\":" + arr(plan.targets.get("chamber two"))
                    + ",\"niche\":[" + n[0] + "," + n[1] + "],\"rockfall\":[" + r[0] + "," + r[1] + "],\"protectedFromX\":" + plan.protectedFromX
                    + ",\"rockfallTop\":" + plan.rockfallTop + ",\"meadowGate\":[0," + MEADOW_Y + ",0],\"labels\":" + plan.labels.size() + "}");
            }
            case "status" -> s.sendMessage(ready ? "Built: seed " + seed + ", palette " + paletteId + ". " + plan.facts : building ? "Building..." : "Not built.");
            default -> s.sendMessage("/cavepreview build [seed] [palette] | rune [moon|ember|moss|calm|off] | tp | gallery | meadow | access <player> on|off | palettes | check | status");
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        if (args.length <= 1) return List.of("build", "tp", "gallery", "meadow", "access", "palettes", "check", "status", "where");
        if (args[0].equalsIgnoreCase("build")) return palettes.keySet();
        if (args[0].equalsIgnoreCase("access") && args.length == 3) return List.of("on", "off");
        return List.of();
    }

    @Override
    public String permission() { return null; } // checked in execute, so the console can always run it

    /**
     * Reads the built blocks back from the world and runs the plan's checks on them: walking, drops and traps, light from
     * the server's own light engine, clear zones, the dead end without access, identical gate ends and creature counts.
     * Prints one line starting PREVIEW-CHECK with JSON, for the bot suite.
     */
    void check(CommandSender s) {
        if (!ready) { s.sendMessage("PREVIEW-CHECK {\"ready\":false}"); return; }
        World w = cave(), m = meadow();
        Checks.Grid world = (x, y, z) -> {
            if (y + OY < w.getMinHeight() || y + OY >= w.getMaxHeight()) return CavePlan.VOID;
            return w.getBlockAt(OX + x, OY + y, OZ + z).getBlockData().getAsString();
        };
        // The same promises generation certified, read back from the placed blocks: a gentle walk to every target.
        Checks.Result walk = Checks.gentle(world, plan.spawn, 1, plan.h - 2);
        List<String> low = Checks.headroom(plan, world);
        Checks.Result jump = Checks.reach(world, plan.spawn, true, 1, plan.h - 2);
        List<String> unreached = new ArrayList<>();
        for (var t : plan.targets.entrySet()) if (!walk.reaches(t.getValue()[0], t.getValue()[1], t.getValue()[2])) unreached.add(t.getKey());
        java.util.function.ToIntFunction<int[]> blockLight = c -> w.getBlockAt(OX + c[0], OY + c[1], OZ + c[2]).getLightFromBlocks();
        List<String> dark = Checks.dark(world, jump, blockLight, Light.MIN);
        // The light a player stands in on every reachable spot, from the server's light engine (hidden light included).
        int lightMin = 15;
        long lightSum = 0;
        for (Checks.Stand st : jump.reached().values()) {
            int y = Blocks.passable(world.get(st.x(), st.fy(), st.z())) ? st.fy() : st.fy() + 1;
            int l = blockLight.applyAsInt(new int[] {st.x(), y, st.z()});
            lightMin = Math.min(lightMin, l);
            lightSum += l;
        }
        double lightMean = jump.reached().isEmpty() ? 0 : lightSum / (double) jump.reached().size();
        List<String> hazards = Checks.hazards(world, 0, 1, 0, plan.w - 1, plan.h - 2, plan.d - 1);
        List<String> zones = Checks.zoneProblems(world, plan.clearZones);
        Checks.Grid noAccess = (x, y, z) -> {
            String r = plan.inRockfall(x, y, z) && Blocks.passable(world.get(x, y, z)) ? plan.rockfallAt(x, y, z) : null;
            return r != null ? r : world.get(x, y, z);
        };
        Checks.Result closed = Checks.reach(noAccess, plan.spawn, true, 1, plan.h - 2);
        int leaks = 0;
        for (Checks.Stand st : closed.reached().values()) if (plan.isProtected(st.x(), st.fy(), st.z())) leaks++;
        int[] g = plan.gate;
        int gateDiff = 0, gateCells = 0;
        for (int a = GateDesign.A0; a <= GateDesign.A1; a++) for (int v = GateDesign.V0; v <= GateDesign.V1; v++) for (int d = GateDesign.D0; d <= GateDesign.D1; d++) {
            String c = w.getBlockAt(OX + g[0] + a, OY + g[1] + v, OZ + g[2] + d).getBlockData().getAsString();
            String o = m.getBlockAt(a, MEADOW_Y + v, d).getBlockData().getAsString();
            gateCells++;
            if (!c.equals(o)) gateDiff++;
        }
        int living = 0;
        for (World x : new World[] {w, m}) for (Entity e : x.getEntities()) if (e instanceof LivingEntity && !(e instanceof Player)) living++;
        String json = "{\"ready\":true,\"seed\":" + seed + ",\"palette\":\"" + paletteId + "\",\"reached\":" + walk.reached().size()
            + ",\"unreached\":" + list(unreached) + ",\"drops\":" + jump.drops().size() + ",\"dark\":" + dark.size()
            + ",\"lightMin\":" + lightMin + ",\"lightMean\":" + String.format(Locale.ROOT, "%.2f", lightMean)
            + ",\"signatureOffAxis\":" + plan.facts.get("signature off arrival axis (deg)")
            + ",\"hazards\":" + hazards.size() + ",\"lowCeilings\":" + low.size()
            + ",\"zoneProblems\":" + zones.size() + ",\"noAccessLeaks\":" + leaks + ",\"gateCells\":" + gateCells + ",\"gateDiff\":" + gateDiff
            + ",\"living\":" + living + ",\"peak\":" + plan.facts.get("peak above lowest floor")
            + ",\"examples\":" + list(join(dark, jump.drops(), hazards, zones, low)) + "}";
        s.sendMessage("PREVIEW-CHECK " + json);
        if (!(s instanceof org.bukkit.command.ConsoleCommandSender)) log.info("PREVIEW-CHECK " + json);
    }

    @SafeVarargs
    static List<String> join(List<String>... ls) {
        List<String> out = new ArrayList<>();
        for (List<String> l : ls) for (String x : l) if (out.size() < 6) out.add(x);
        return out;
    }

    static String arr(int[] a) { return "[" + a[0] + "," + a[1] + "," + a[2] + "]"; }

    static String list(List<String> l) {
        StringBuilder sb = new StringBuilder("[");
        for (String x : l) sb.append(sb.length() > 1 ? "," : "").append('"').append(x.replace("\"", "'")).append('"');
        return sb.append(']').toString();
    }

    /** Where the plan sits in the preview world, for the bot suite: origin x y z, gate, spawn, passage. */
    public String where() {
        return OX + " " + OY + " " + OZ;
    }
}
