package com.extantape.waycave;

import com.extantape.waycave.CaveStays.Stay;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * The cave is a harm-free travel realm (D371, K1031). While cave.harm-free is on, a player in the cave's world:
 * <ul>
 *   <li>takes no damage apart from /kill, and falling into the void puts them back at the cave's spawn,</li>
 *   <li>has full food that never drops,</li>
 *   <li>plays in adventure mode, unless they have waycave.admin.keepmode, which keeps their own mode.</li>
 * </ul>
 * On the way in, the game mode, food, saturation and health they had are written to {@link CaveStays}. On the way out
 * they get them back: food, saturation and health before Multiverse-Inventories saves the cave's profile, so the cave
 * never feeds or heals anyone for free, and the game mode once Multiverse-Core has set the world's own. A quit, a crash
 * or a stop changes nothing, since the record stays on disk until they leave. If it can't be read, they get survival,
 * full food and full health, and nobody is left in adventure outside the cave.
 *
 * <p>Multiverse-Core sets each world's game mode itself (enforce-gamemode). Waycave never sets a different one: where
 * Multiverse will set a mode, Waycave uses that mode, and only fills in where Multiverse leaves a player alone.
 */
final class CaveHaven implements Listener {
    /** Keeps a player's own game mode in the cave. Off by default, and waycave.admin doesn't grant it. */
    static final String KEEP_MODE = "waycave.admin.keepmode";

    /** What happens to one hit of damage to a player in the cave. */
    enum Hit { LET_THROUGH, CANCEL, CANCEL_AND_RESCUE }

    static Hit hit(EntityDamageEvent.DamageCause cause) {
        if (cause == EntityDamageEvent.DamageCause.KILL) return Hit.LET_THROUGH; // /kill is an admin's last resort
        // Cancelling the void alone would leave them falling for good, so they go back to the cave's spawn.
        if (cause == EntityDamageEvent.DamageCause.VOID) return Hit.CANCEL_AND_RESCUE;
        return Hit.CANCEL;
    }

    /** Hunger may go up (eating still works) but never down. */
    static boolean stopsHunger(int from, int to) {
        return to < from;
    }

    /**
     * The game mode a player in the cave should be in, or null to leave them as they are. Everyone plays in adventure,
     * apart from a player with the keep-mode permission, who keeps their own mode (own, from the way in; null if unknown).
     */
    static GameMode inCave(GameMode current, boolean keepMode, GameMode own) {
        if (keepMode) return own != null && own != current ? own : null;
        return current == GameMode.ADVENTURE ? null : GameMode.ADVENTURE;
    }

    /** Whether a game mode change for a player in the cave is refused. */
    static boolean refusesChange(GameMode to, boolean keepMode) {
        return !keepMode && to != GameMode.ADVENTURE;
    }

    /**
     * The game mode a player who has left the cave should be in. enforced: the mode Multiverse puts them in there (null
     * when it leaves them alone). own: their mode from the way in (null if unknown). worldMode: the world's own mode
     * (null if nobody sets one). Multiverse wins, so the two never fight; unknown is survival; and nobody stays in
     * adventure outside the cave unless that world is played in adventure.
     */
    static GameMode onLeave(GameMode enforced, GameMode own, GameMode worldMode) {
        if (enforced != null) return enforced;
        GameMode to = own != null ? own : GameMode.SURVIVAL;
        return to == GameMode.ADVENTURE && worldMode != GameMode.ADVENTURE ? GameMode.SURVIVAL : to;
    }

    private final WaycavePlugin plugin;
    private final CaveStays stays;
    /** Game modes seen at the very start of a world change into the cave, before anything changes them. */
    private final Map<UUID, GameMode> arriving = new HashMap<>();
    /** Players coming in from a flat world, whose creative was the flat world's and not their own. */
    private final java.util.Set<UUID> fromFlat = new java.util.HashSet<>();

    CaveHaven(WaycavePlugin plugin) {
        this.plugin = plugin;
        this.stays = new CaveStays(new File(plugin.getDataFolder(), CaveStays.FILE), plugin.getLogger());
    }

    private boolean on() {
        CaveSafety safety = plugin.safety();
        return safety != null && safety.harmFree();
    }

    private boolean cave(World world) {
        CaveSafety safety = plugin.safety();
        return world != null && safety != null && world.getName().equals(safety.world());
    }

    private static boolean keepsMode(Player player) {
        return player.hasPermission(KEEP_MODE);
    }

    /** A player arriving from a flat world without keep-mode has the flat world's creative, which isn't theirs to keep. */
    private boolean cameFromFlat(World from, boolean keepMode) {
        FlatRules rules = plugin.flatRules();
        return !keepMode && from != null && rules != null && rules.covers(from.getName());
    }

    /** Ticks to wait so Multiverse's own game mode has been set first. */
    private long afterWorldManager() {
        Worlds worlds = plugin.worlds();
        return (worlds == null ? 0 : worlds.modeDelay()) + 1L;
    }

    /** At start-up and after a reload: sets the world's own settings, and treats anyone already inside as just joined. */
    void apply(World world) {
        if (!on() || !cave(world)) return;
        if (plugin.worlds() != null) {
            List<String> changed = plugin.worlds().makeHarmFree(world);
            if (!changed.isEmpty()) {
                plugin.getLogger().info("The cave is a harm-free travel realm (cave.harm-free), so its world is now set to "
                    + String.join(", ", changed) + ".");
            }
        }
        for (Player player : world.getPlayers()) joinedInside(player);
    }

    // ---- In the cave ----

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !on() || !cave(player.getWorld())) return;
        Hit hit = hit(event.getCause());
        if (hit == Hit.LET_THROUGH) return;
        event.setCancelled(true);
        if (hit == Hit.CANCEL_AND_RESCUE) {
            // On the next tick, outside the damage call, so the move isn't made from inside the server's own tick of them.
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline() || !cave(player.getWorld())) return;
                Location spawn = plugin.worlds().spawnOf(player.getWorld());
                player.setFallDistance(0);
                player.teleport(spawn);
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHunger(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player) || !on() || !cave(player.getWorld())) return;
        if (stopsHunger(player.getFoodLevel(), event.getFoodLevel())) event.setCancelled(true);
    }

    /** An admin's /gamemode or another plugin can't take a player in the cave out of adventure, unless they keep their mode. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        if (!on() || !cave(player.getWorld()) || !refusesChange(event.getNewGameMode(), keepsMode(player))) return;
        event.setCancelled(true);
        plugin.getLogger().info(player.getName() + " stays in adventure mode: they're in the cave. A player with "
            + KEEP_MODE + " keeps their own game mode there.");
    }

    /** /kill is let through. The respawn gives full food and health, so that's what they're owed now; the mode stays. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        Stay stay = stays.get(player.getUniqueId());
        if (stay == null || !cave(player.getWorld())) return;
        stays.put(player.getUniqueId(), new Stay(stay.mode(), Stay.FULL_FOOD, Stay.DEFAULT_SATURATION, maxHealth(player)));
    }

    private static void keepFull(Player player) {
        player.setFoodLevel(Stay.FULL_FOOD);
        player.setSaturation(Stay.FULL_FOOD);
        player.setExhaustion(0);
    }

    /** Game mode for a player in the cave, once Multiverse has set the world's own. */
    private void settleInside(Player player) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || !on() || !cave(player.getWorld())) return;
            Stay stay = stays.get(player.getUniqueId());
            GameMode to = inCave(player.getGameMode(), keepsMode(player), stay == null ? null : stay.mode());
            if (to != null) player.setGameMode(to);
        }, afterWorldManager());
    }

    private void joinedInside(Player player) {
        UUID id = player.getUniqueId();
        Stay owed = stays.owed(id, player.getLastSeen());
        if (owed == null) {
            // Inside with nothing on record: the first start with this version. Food and health may already be the
            // cave's, so they're unknown. A mode other than adventure is still the player's own.
            GameMode mode = player.getGameMode();
            stays.put(id, Stay.UNKNOWN.withMode(mode == GameMode.ADVENTURE ? null : mode));
        } else if (stays.get(id) == null) {
            stays.put(id, Stay.UNKNOWN); // owed an unknown state, since records were lost
        }
        keepFull(player);
        settleInside(player);
    }

    // ---- Coming and going ----

    /**
     * First of all, before Multiverse-Inventories (LOW) saves one profile and loads the next. A player leaving the cave
     * gets their food, saturation and health back here, so the profile saved is theirs and not the cave's. A player
     * coming in has their game mode noted before anything changes it.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChangedWorldFirst(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        boolean into = cave(player.getWorld()), from = cave(event.getFrom());
        if (into && !from) {
            arriving.put(player.getUniqueId(), player.getGameMode());
            if (cameFromFlat(event.getFrom(), keepsMode(player))) fromFlat.add(player.getUniqueId());
        } else if (from && !into) {
            Stay stay = stays.get(player.getUniqueId());
            if (stay == null) return; // came in while harm-free was off: nothing was changed, so nothing to give back
            giveBackStats(player, stay);
            settleOutside(player, stay);
        }
    }

    /** Last, once Multiverse-Inventories has loaded the cave's profile: that's what the player is owed on the way out. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        GameMode mode = arriving.remove(player.getUniqueId());
        boolean flatMode = fromFlat.remove(player.getUniqueId());
        if (!cave(player.getWorld()) || cave(event.getFrom()) || !on()) return;
        if (mode == null) mode = player.getGameMode();
        if (flatMode) mode = null; // unknown: on the way out, Multiverse's mode or survival, never the flat world's creative
        stays.put(player.getUniqueId(), new Stay(mode, player.getFoodLevel(), player.getSaturation(), player.getHealth()));
        keepFull(player);
        settleInside(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (cave(player.getWorld())) {
            if (on()) joinedInside(player);
            return;
        }
        UUID id = player.getUniqueId();
        Stay stay = stays.owed(id, player.getLastSeen());
        if (stay == null) return;
        // Records were lost and this player isn't in adventure: nothing is stuck, so nothing is changed.
        if (stays.get(id) == null && player.getGameMode() != GameMode.ADVENTURE) return;
        // They left the cave while Waycave wasn't watching: a crash, a stop, or a world that moved them at join.
        // Food and health go back only where they share the cave's inventories, so nothing crosses between groups.
        if (sharesInventories(player.getWorld())) giveBackStats(player, stay);
        settleOutside(player, stay);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        arriving.remove(event.getPlayer().getUniqueId());
        fromFlat.remove(event.getPlayer().getUniqueId());
    }

    private static void giveBackStats(Player player, Stay stay) {
        int food = stay.foodOrFull();
        player.setFoodLevel(food);
        player.setSaturation(stay.saturationOrDefault(food));
        player.setHealth(stay.healthOr(maxHealth(player)));
    }

    /** Game mode for a player out of the cave, once Multiverse has set the world's own. Their record goes then. */
    private void settleOutside(Player player, Stay stay) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || cave(player.getWorld())) return; // gone, or back in with a fresh record
            Worlds worlds = plugin.worlds();
            World world = player.getWorld();
            GameMode to = onLeave(worlds == null ? null : worlds.enforcedMode(player, world), stay.mode(),
                worlds == null ? null : worlds.worldMode(world));
            if (player.getGameMode() != to) player.setGameMode(to);
            stays.remove(player.getUniqueId());
        }, afterWorldManager());
    }

    private boolean sharesInventories(World world) {
        if (plugin.getServer().getPluginManager().getPlugin("Multiverse-Inventories") == null) return true; // nothing swaps
        CaveSafety safety = plugin.safety();
        Station station = plugin.station();
        if (station == null || safety == null) return false;
        station.loadGroups();
        return station.inventoryGroup(world.getName()).equals(station.inventoryGroup(safety.world()));
    }

    private static double maxHealth(Player player) {
        AttributeInstance max = player.getAttribute(Attribute.MAX_HEALTH);
        return max == null ? 20.0 : max.getValue();
    }
}
