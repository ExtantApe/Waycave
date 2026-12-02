package com.extantape.waycave;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * The cave is a harm-free travel realm (D371). While cave.harm-free is on, a player in the cave's world takes no damage
 * apart from /kill, falling into the void puts them back at the cave's spawn, their hunger doesn't drop, and they play
 * in adventure mode. Hostile mobs are kept out by {@link MobGuard}.
 *
 * <p>The world itself is set to adventure with hunger and PvP off through Multiverse at start-up, so Multiverse switches
 * players on the way in and out as it does for every world. This class is the backstop: it never lets damage or hunger
 * through even if the world's settings are changed by hand, and it moves anyone found in survival in the cave to
 * adventure, then back to survival on the way out if the world they go to is a survival one.
 */
final class CaveHaven implements Listener {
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

    /** The game mode a player arriving in the cave is switched to, or null to leave them as they are. */
    static GameMode onEnter(GameMode current) {
        return current == GameMode.SURVIVAL ? GameMode.ADVENTURE : null;
    }

    private final WaycavePlugin plugin;
    /** Players this class switched to adventure, so only those are switched back, and only to a survival world. */
    private final Set<UUID> switched = new HashSet<>();

    CaveHaven(WaycavePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean on() {
        CaveSafety safety = plugin.safety();
        return safety != null && safety.harmFree();
    }

    private boolean cave(World world) {
        CaveSafety safety = plugin.safety();
        return world != null && safety != null && world.getName().equals(safety.world());
    }

    /** At start-up and after a reload: sets the world's own settings and moves anyone already inside to adventure. */
    void apply(World world) {
        if (!on() || !cave(world)) return;
        List<String> changed = plugin.worlds().makeHarmFree(world);
        if (!changed.isEmpty()) {
            plugin.getLogger().info("The cave is a harm-free travel realm (cave.harm-free), so its world is now set to "
                + String.join(", ", changed) + ".");
        }
        for (Player player : world.getPlayers()) enter(player);
    }

    private void enter(Player player) {
        GameMode to = onEnter(player.getGameMode());
        if (to == null) return;
        player.setGameMode(to);
        switched.add(player.getUniqueId());
    }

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

    /** MONITOR and a tick later, so Multiverse's own game mode for the world has been applied first. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        boolean fromCave = cave(event.getFrom());
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || !on()) return;
            if (cave(player.getWorld())) {
                enter(player);
            } else if (fromCave && switched.remove(player.getUniqueId()) && player.getGameMode() == GameMode.ADVENTURE
                && plugin.worlds().isSurvival(player.getWorld())) {
                player.setGameMode(GameMode.SURVIVAL);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && on() && cave(player.getWorld())) enter(player);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        switched.remove(event.getPlayer().getUniqueId());
    }
}
