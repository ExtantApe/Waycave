package com.extantape.waycave;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.AsyncStructureSpawnEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Flat worlds are for building (owner, 2026-12-07: "in all flatlands, there should be zero mobs and nothing other than
 * the Waygate (no Mobbits allowed, either to come out or follow in). The idea is a true creative platform.").
 * {@link FlatRules} says which worlds those are. In each of them:
 *
 * <ul>
 *   <li>No mob ever spawns, however it's made: the world, a spawner, an egg, breeding, a command or another plugin,
 *       Mobbits included. The world's own spawning rules are turned off too, so the server doesn't even try.</li>
 *   <li>No mob comes in from another world, by teleport or portal.</li>
 *   <li>Mobs already there are dealt with as their chunks load, by {@link FlatFinds}: cleared, or for a pet, sent to its
 *       owner outside, and never deleted.</li>
 *   <li>Mobbits never come out there and never follow anyone in: through Mobbits' API they're kept off in the world, and
 *       sent home, with a kind word, as their player arrives.</li>
 *   <li>No structure generates in new ground. Ground already generated keeps what it has.</li>
 *   <li>Everyone plays in creative, no player can hurt another, and the bedrock floor can't be broken: {@link FlatPlay}.</li>
 * </ul>
 *
 * The ground itself is the players' to break and build on. Only the area around the Waygate is protected, by
 * {@link Protection}, as everywhere else.
 */
final class FlatWorlds implements Listener {
    /** The world's own spawning rules, all turned off in a flat world. Read when needed, once the server's registries exist. */
    static List<GameRule<Boolean>> spawnRules() {
        return List.of(GameRules.SPAWN_MOBS, GameRules.SPAWN_MONSTERS, GameRules.SPAWNER_BLOCKS_WORK, GameRules.SPAWN_PATROLS,
            GameRules.SPAWN_PHANTOMS, GameRules.SPAWN_WANDERING_TRADERS, GameRules.SPAWN_WARDENS);
    }
    static final long MESSAGE_GAP_MS = 3000;

    private final WaycavePlugin plugin;
    private final Supplier<FlatRules> rules;
    private final MobbitsLink mobbits;
    private final Set<String> logged = java.util.concurrent.ConcurrentHashMap.newKeySet(); // structure events come off the main thread
    /** When each player last got each line, so one line never hides a different one. */
    private final Map<UUID, Map<String, Long>> lastMessage = new HashMap<>();
    private final FlatFinds finds;
    private final FlatPlay play;

    FlatWorlds(WaycavePlugin plugin, Supplier<FlatRules> rules, MobbitsLink mobbits) {
        this.plugin = plugin;
        this.rules = rules;
        this.mobbits = mobbits;
        this.finds = new FlatFinds(plugin, this::flat);
        this.play = new FlatPlay(plugin, this::flat);
    }

    /** The part that deals with mobs already there, pets included. A listener of its own. */
    FlatFinds finds() { return finds; }

    /** Creative only, no player hurting another, and a floor nobody breaks. A listener of its own. */
    FlatPlay play() { return play; }

    private boolean flat(World world) {
        FlatRules r = rules.get();
        return world != null && r != null && r.covers(world.getName());
    }

    private boolean flat(Location at) {
        return at != null && flat(at.getWorld());
    }

    /** Every loaded flat world, set up now. At startup, once every world is loaded, and after /gate reload. */
    void applyAll() {
        List<String> names = new ArrayList<>();
        for (World w : Bukkit.getWorlds()) if (flat(w)) {
            apply(w);
            names.add(w.getName());
        }
        plugin.getLogger().info(names.isEmpty() ? "No flat worlds are loaded (flat-worlds.worlds: " + rules.get().patterns() + ")."
            : "Flat worlds, kept for building with no mobs: " + String.join(", ", names) + ".");
    }

    /** Turns off the world's own spawning, clears wild mobs already loaded, and tells Mobbits to keep out. */
    void apply(World world) {
        List<String> changed = new ArrayList<>();
        for (GameRule<Boolean> rule : spawnRules()) {
            try {
                if (!Boolean.FALSE.equals(world.getGameRuleValue(rule)) && world.setGameRule(rule, false)) changed.add(rule.getKey().getKey());
            } catch (RuntimeException | LinkageError ignored) {
                // A rule this server version doesn't have: the spawn guard below still refuses every mob.
            }
        }
        if (!changed.isEmpty()) plugin.getLogger().info("Flat world " + world.getName() + ": turned off " + String.join(", ", changed)
            + ". These stay off if the world is later taken out of flat-worlds.worlds; turn them back on with /gamerule.");
        clear(world.getName(), world.getEntities());
        MobbitsLink.Api api = mobbits.api();
        if (api != null) api.keepOff(world.getName());
        play.apply(world);
    }

    private void clear(String world, List<Entity> entities) {
        int cleared = finds.handle(world, entities);
        if (cleared > 0) plugin.getLogger().info("Flat world " + world + ": cleared " + cleared + " mob" + (cleared == 1 ? "" : "s") + " nobody owns.");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldLoad(WorldLoadEvent event) {
        if (flat(event.getWorld())) apply(event.getWorld());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        if (flat(event.getWorld())) clear(event.getWorld().getName(), event.getEntities());
    }

    /** Every mob, whoever makes it. Armor stands, displays and other things that aren't mobs are left alone. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(CreatureSpawnEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !flat(event.getLocation())) return;
        event.setCancelled(true);
        String reason = event.getSpawnReason().name();
        note("SPAWN " + mob.getType() + " " + reason, "Stopped a " + mob.getType().getKey().getKey() + " spawn (" + reason + ") in flat world "
            + event.getLocation().getWorld().getName() + ". (Said once per kind until restart.)");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTeleport(EntityTeleportEvent event) {
        arrival(event, event.getEntity(), event.getFrom(), event.getTo());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPortal(EntityPortalEvent event) {
        arrival(event, event.getEntity(), event.getFrom(), event.getTo());
    }

    /** Turning a mob back only cancels its trip, so it stays where it was, unharmed. */
    private void arrival(Cancellable event, Entity entity, Location from, Location to) {
        if (!(entity instanceof Mob mob) || !flat(to) || (from != null && to.getWorld().equals(from.getWorld()))) return;
        event.setCancelled(true);
        note("ARRIVE " + mob.getType(), "Turned back a " + mob.getType().getKey().getKey() + " on its way into flat world " + to.getWorld().getName()
            + ". It stays where it was. (Said once per kind until restart.)");
    }

    /** New ground in a flat world never gets a village, temple or any other structure. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onStructure(AsyncStructureSpawnEvent event) {
        if (!flat(event.getWorld())) return;
        event.setCancelled(true);
        note("STRUCTURE " + event.getWorld().getName(), "Kept structures out of new ground in flat world " + event.getWorld().getName()
            + ". (Said once per world until restart.)");
    }

    /** A spawn egg used in a flat world: refused, with a word, so a player knows why nothing happened. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEgg(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_AIR) return;
        ItemStack item = event.getItem();
        if (item == null || !item.getType().name().endsWith("_SPAWN_EGG") || !flat(event.getPlayer().getWorld())) return;
        event.setCancelled(true);
        tell(event.getPlayer(), "flat-no-mobs");
    }

    /**
     * A player on their way into a flat world, by a Waygate or any other way: their Mobbits go home first, and they're
     * told so, kindly. Mobbits itself won't send one out there either, since it's been asked to keep off.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Location to = event.getTo();
        if (to == null || !flat(to) || to.getWorld().equals(event.getFrom().getWorld())) return;
        MobbitsLink.Api api = mobbits.api();
        if (api == null) return;
        api.keepOff(to.getWorld().getName()); // in case the world was made after startup
        Player player = event.getPlayer();
        if (!api.hasMobbitOut(player)) return;
        if (api.sendHome(player)) tell(player, "flat-mobbits-home");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        lastMessage.remove(event.getPlayer().getUniqueId());
    }

    /** A line goes out unless the same line went to the same player in the last few seconds. */
    static boolean due(Long lastSameLine, long now) {
        return lastSameLine == null || now - lastSameLine >= MESSAGE_GAP_MS;
    }

    private void tell(Player player, String key) {
        long now = System.currentTimeMillis();
        Map<String, Long> told = lastMessage.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());
        if (!due(told.get(key), now)) return;
        told.put(key, now);
        Settings s = plugin.settings();
        var text = s == null ? null : s.message(key);
        if (text != null) player.sendMessage(text);
    }

    private void note(String kind, String line) {
        if (logged.add(kind)) plugin.getLogger().info(line);
    }
}
