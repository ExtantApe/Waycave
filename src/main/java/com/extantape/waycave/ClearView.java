package com.extantape.waycave;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

/**
 * /gate clearview: takes hanging vines, roots and dripstone out of the clear zones of a cave that's already built, and
 * keeps it lit with invisible light blocks. It only ever turns those hanging blocks into air, and air into light, inside
 * the cave's own open space. What it changed is recorded first, so undo puts it back, and only where nothing else has
 * changed the block since.
 */
final class ClearView {
    enum Mode { PREVIEW, APPLY, UNDO }

    /** The answer: whether it did what was asked, in words, with the numbers for scripts. */
    record Result(boolean ok, String message, int removed, int lights, int dim) {}

    static final Set<Material> HANGING = Set.of(Material.CAVE_VINES, Material.CAVE_VINES_PLANT, Material.HANGING_ROOTS,
        Material.POINTED_DRIPSTONE, Material.VINE, Material.WEEPING_VINES, Material.WEEPING_VINES_PLANT);
    /** How long the server's own light is given to settle before it's read. */
    private static final long SETTLE_TICKS = 80;

    private final WaycavePlugin plugin;
    private boolean busy;

    ClearView(WaycavePlugin plugin) {
        this.plugin = plugin;
    }

    boolean busy() {
        return busy;
    }

    private File recordFile() {
        return new File(plugin.getDataFolder(), "clearview-undo.yml");
    }

    /** Why nothing can be done right now, or null. */
    private String notNow(World world) {
        if (busy) return "A clearview is already running.";
        if (world == null) return "The cave's world isn't loaded.";
        if (!plugin.cave().exists()) return "There's no cave yet.";
        if (plugin.cave().seeded() != null || plugin.cave().interrupted()) return "The cave has been rebuilt from a seed, and clearview only knows the old cave's shape.";
        if (plugin.rebuild() != null && plugin.rebuild().busy()) return "The cave is being rebuilt. Try again when it's done.";
        if (plugin.station().generating() || plugin.cave().needsBuild()) return "The cave isn't built, or is being built. Try again when it's done.";
        return null;
    }

    CompletableFuture<Result> run(Mode mode) {
        World world = Bukkit.getWorld(plugin.settings().stationWorld);
        String refused = notNow(world);
        if (refused != null) return CompletableFuture.completedFuture(new Result(false, refused + " Nothing changed.", 0, 0, 0));
        busy = true;
        CompletableFuture<Result> done = new CompletableFuture<>();
        CaveShape shape = plugin.cave().shape();
        int ox = plugin.cave().originX(), oz = plugin.cave().originZ();
        List<CompletableFuture<Chunk>> loads = new ArrayList<>();
        for (int cx = (ox + shape.minX) >> 4; cx <= (ox + shape.minX + shape.width) >> 4; cx++) {
            for (int cz = (oz + shape.minZ) >> 4; cz <= (oz + shape.minZ + shape.depth) >> 4; cz++) loads.add(world.getChunkAtAsync(cx, cz, true));
        }
        CompletableFuture.allOf(loads.toArray(new CompletableFuture[0])).whenComplete((v, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            List<Chunk> held = new ArrayList<>();
            for (CompletableFuture<Chunk> load : loads) {
                Chunk chunk = load.isCompletedExceptionally() ? null : load.getNow(null);
                if (chunk != null && chunk.addPluginChunkTicket(plugin)) held.add(chunk);
            }
            Runnable release = () -> {
                held.forEach(chunk -> chunk.removePluginChunkTicket(plugin));
                busy = false;
            };
            try {
                if (error != null) throw new IllegalStateException("couldn't load the cave's chunks", error);
                String still = plugin.cave().needsBuild() ? "The cave changed while it was loading." : null;
                if (still != null) {
                    release.run();
                    done.complete(new Result(false, still + " Nothing changed.", 0, 0, 0));
                    return;
                }
                Supplier<Result> then = switch (mode) {
                    case PREVIEW -> preview(world);
                    case APPLY -> apply(world);
                    case UNDO -> undo(world);
                };
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    try {
                        done.complete(then.get());
                    } catch (RuntimeException e) {
                        done.complete(failed(e));
                    } finally {
                        release.run();
                    }
                }, mode == Mode.APPLY ? SETTLE_TICKS : 1L);
            } catch (RuntimeException e) {
                release.run();
                done.complete(failed(e));
            }
        }));
        return done;
    }

    private Result failed(RuntimeException e) {
        plugin.getLogger().log(Level.SEVERE, "clearview failed", e);
        return new Result(false, "clearview failed: " + e.getMessage() + ". See the console. /gate clearview undo puts back anything it changed.", 0, 0, 0);
    }

    /** The clear zones of the cave as it stands, in plan coordinates: its gate places, and every gate and sign now in it. */
    ClearZones zones() {
        Cave cave = plugin.cave();
        ClearZones zones = ClearZones.ofPlan(cave.plan(), plugin.settings().board.distance());
        for (Gate g : plugin.store().inWorld(plugin.settings().stationWorld)) {
            int width = plugin.settings().look(plugin.lookName(g)).width();
            zones.facing(g.x - cave.originX(), g.z - cave.originZ(), faceOf(g), Math.max(ClearZones.GATE_SIDE, width / 2 + 4));
        }
        for (Station.Platform platform : plugin.station().platforms()) {
            Gate middle = platform.gates().get(platform.gates().size() / 2);
            zones.facing(middle.x - cave.originX(), middle.z - cave.originZ(), faceOf(middle), ClearZones.SIGN_SIDE);
        }
        return zones;
    }

    private static char faceOf(Gate g) {
        return g.facing.name().charAt(0);
    }

    private Block block(World world, int x, int y, int z) {
        Cave cave = plugin.cave();
        return world.getBlockAt(cave.originX() + x, cave.originY() + y, cave.originZ() + z);
    }

    private ClearPlan plan(World world) {
        return ClearPlan.of(plugin.cave().shape(), zones(), new ClearPlan.Probe() {
            @Override
            public ClearPlan.Cell at(int x, int y, int z) {
                Material type = block(world, x, y, z).getType();
                if (HANGING.contains(type)) return ClearPlan.Cell.HANGING;
                if (type.isAir()) return ClearPlan.Cell.AIR;
                return !type.isSolid() && type != Material.WATER && type != Material.LAVA ? ClearPlan.Cell.THROUGH : ClearPlan.Cell.BLOCK;
            }

            @Override
            public int shines(int x, int y, int z) {
                return block(world, x, y, z).getBlockData().getLightEmission();
            }
        });
    }

    private Supplier<Result> preview(World world) {
        ClearPlan plan = plan(world);
        String message = plan.nothingToDo() ? "Dry run: nothing to change."
            : "Dry run, nothing changed: " + plan.remove().size() + " hanging blocks would come out of the clear zones and "
                + plan.lights().size() + " invisible lights would go in. /gate clearview apply does it; /gate clearview undo puts it back.";
        if (!plan.dim().isEmpty()) message += " " + plan.dim().size() + " walkable spots would still be below light " + CaveShape.MIN_LIGHT + ".";
        int[] real = realLight(world);
        message += " Right now the server's own light is below " + CaveShape.MIN_LIGHT + " on " + real[1] + " walkable spots (dimmest " + real[0] + ").";
        Result result = new Result(true, message, plan.remove().size(), plan.lights().size(), plan.dim().size());
        return () -> result;
    }

    private Supplier<Result> apply(World world) {
        ClearPlan plan = plan(world);
        if (plan.nothingToDo()) {
            Result nothing = new Result(true, "Nothing to change.", 0, 0, plan.dim().size());
            return () -> nothing;
        }
        String built = plugin.cave().built();
        ClearRecord record;
        try {
            record = ClearRecord.load(recordFile());
            if (record != null && !record.fits(world.getName(), built)) {
                // From before the cave was built again: it can't be undone onto this build, but it's kept.
                aside(recordFile(), "clearview-undo.old.yml");
                record = null;
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "clearview won't run over a record it can't read", e);
            Result refused = new Result(false, "Nothing changed: " + e.getMessage(), 0, 0, 0);
            return () -> refused;
        }
        if (record == null) record = new ClearRecord(world.getName(), built);
        List<Block> blocks = new ArrayList<>();
        List<BlockData> after = new ArrayList<>();
        BlockData air = Material.AIR.createBlockData();
        BlockData light = Bukkit.createBlockData("minecraft:light[level=" + LightField.FILL_LEVEL + "]");
        // A removed vine's cell may take a light too, so the removals come first.
        for (ClearPlan.Spot s : plan.remove()) {
            Block b = block(world, s.x(), s.y(), s.z());
            record.add(b.getX(), b.getY(), b.getZ(), b.getBlockData().getAsString(), air.getAsString());
            blocks.add(b);
            after.add(air);
        }
        Set<ClearPlan.Spot> removed = new java.util.HashSet<>(plan.remove());
        for (ClearPlan.Spot s : plan.lights()) {
            Block b = block(world, s.x(), s.y(), s.z());
            record.add(b.getX(), b.getY(), b.getZ(), removed.contains(s) ? air.getAsString() : b.getBlockData().getAsString(), light.getAsString());
            blocks.add(b);
            after.add(light);
        }
        try {
            record.save(recordFile()); // before any block changes: no record, no change
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "clearview couldn't save its record", e);
            Result refused = new Result(false, "Nothing changed: the record for undo couldn't be saved. See the console.", 0, 0, 0);
            return () -> refused;
        }
        for (int i = 0; i < blocks.size(); i++) blocks.get(i).setBlockData(after.get(i), false);
        int removals = plan.remove().size(), added = plan.lights().size();
        return () -> {
            int[] real = realLight(world);
            String message = "Took " + removals + " hanging blocks out of the clear zones and added " + added + " invisible lights. "
                + (real[1] == 0 ? "The server's own light is " + CaveShape.MIN_LIGHT + " or more on every walkable block (dimmest " + real[0] + "). "
                    : real[1] + " walkable spots read below light " + CaveShape.MIN_LIGHT + " (dimmest " + real[0] + "). ")
                + "/gate clearview undo puts it back.";
            plugin.getLogger().info("clearview: " + message);
            return new Result(true, message, removals, added, real[1]);
        };
    }

    /** The server's own block light where people stand: the dimmest, and how many walkable columns are below the floor. */
    private int[] realLight(World world) {
        CaveShape shape = plugin.cave().shape();
        int low = 15, below = 0;
        for (int x = shape.minX; x < shape.minX + shape.width; x++) {
            for (int z = shape.minZ; z < shape.minZ + shape.depth; z++) {
                if (!shape.walkable(x, z)) continue;
                int f = shape.floorAt(x, z);
                int here = Math.min(block(world, x, f, z).getLightFromBlocks(), block(world, x, f + 1, z).getLightFromBlocks());
                low = Math.min(low, here);
                if (here < CaveShape.MIN_LIGHT) below++;
            }
        }
        return new int[] {low, below};
    }

    private Supplier<Result> undo(World world) {
        String message;
        boolean ok = false;
        int back = 0;
        try {
            ClearRecord record = ClearRecord.load(recordFile());
            if (record == null) message = "There's nothing to undo.";
            else if (!record.fits(world.getName(), plugin.cave().built())) {
                message = "The cave was built again since that clearview, so there's nothing to put back. Nothing changed.";
            } else {
                int left = 0;
                List<Map.Entry<String, ClearRecord.Change>> changes = new ArrayList<>(record.changes.entrySet());
                for (int i = changes.size() - 1; i >= 0; i--) {
                    String[] at = changes.get(i).getKey().split(" ");
                    Block b = world.getBlockAt(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
                    String now = b.getBlockData().getAsString();
                    if (now.equals(changes.get(i).getValue().after())) {
                        b.setBlockData(Bukkit.createBlockData(changes.get(i).getValue().before()), false);
                        back++;
                    } else if (!now.equals(changes.get(i).getValue().before())) {
                        left++; // something else changed it since: leave it
                    }
                }
                aside(recordFile(), "clearview-undone.yml");
                message = "Put back " + back + " blocks." + (left > 0 ? " Left " + left + " that had been changed since." : "");
                plugin.getLogger().info("clearview undo: " + message);
                ok = true;
            }
        } catch (IOException | IllegalArgumentException e) {
            plugin.getLogger().log(Level.SEVERE, "clearview undo failed", e);
            message = "Undo failed: " + e.getMessage();
        }
        Result result = new Result(ok, message, back, 0, 0);
        return () -> result;
    }

    private static void aside(File file, String name) throws IOException {
        Files.move(file.toPath(), new File(file.getParentFile(), name).toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
