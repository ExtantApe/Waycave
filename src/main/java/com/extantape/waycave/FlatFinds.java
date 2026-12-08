package com.extantape.waycave;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * What happens to a mob found in a flat world as its chunk loads, or when the world is listed (owner, 2026-12-07:
 * "Remove all non-player mobs from flat worlds, but pets must never be lost").
 *
 * <ul>
 *   <li>Another plugin's NPC (Citizens) isn't a mob to the owner: it stays, and is logged.</li>
 *   <li>A Mobbit goes back to its owner's Wayhaven. Mobbits keeps every Mobbit in its own save, and takes one back
 *       whenever its body leaves the world, so removing the body loses nothing.</li>
 *   <li>A tamed pet, the only kind with an owner Waycave trusts, is sent to a safe spot outside the flat worlds: beside
 *       its owner, where they last stood, their respawn point or the main world's spawn, each checked at the moment of
 *       the move. The owner is told once it has arrived.</li>
 *   <li>A mob with a name, on a lead, trusting or liking a player, or a pet with no safe place to go, stays where it is,
 *       safe in a world with no mobs, and is logged. A named mob is never deleted, hostile or not.</li>
 *   <li>Anything else, hostile or nobody's, is cleared, and drops what it held or wore where it stood.</li>
 * </ul>
 *
 * Logs name the kind of mob, the world and what happened, never a player or a place.
 */
final class FlatFinds implements Listener {
    enum Fate { KEEP_NPC, WAYHAVEN, CLEAR, SEND_PET, KEEP_PET }

    /**
     * What's known about a mob found in a flat world. owner is the player who tamed it, when that's known; owned covers
     * every other sign it's someone's (a lead, trust, an allay's liked player).
     */
    record Found(boolean npc, boolean mobbit, boolean hostile, UUID owner, boolean owned, boolean named) {}

    static Fate fate(Found f) {
        if (f.npc()) return Fate.KEEP_NPC;
        if (f.mobbit()) return Fate.WAYHAVEN;
        if (f.owner() != null) return Fate.SEND_PET;
        if (f.named()) return Fate.KEEP_PET; // never delete a named mob, hostile or not
        if (f.hostile()) return Fate.CLEAR;
        if (f.owned()) return Fate.KEEP_PET;
        return Fate.CLEAR;
    }

    /** Where a pet goes, in order: beside its owner, where they last stood, their respawn point, the main world's spawn. */
    enum Place { WITH_YOU, LAST, RESPAWN, SPAWN }

    record Choice(Place place, Location at) {}

    /**
     * The first candidate, in order, for which {@code safeSpot} gives a spot, with that spot; or null when none does.
     * Candidates may be null. safeSpot is asked at the moment of the send and may move the spot a little.
     */
    static Choice choose(Map<Place, Location> candidates, Function<Location, Location> safeSpot) {
        for (Place p : Place.values()) {
            Location at = candidates.get(p);
            Location safe = at == null ? null : safeSpot.apply(at);
            if (safe != null) return new Choice(p, safe);
        }
        return null;
    }

    /** How many times a move is tried before the pet is left where it is. Retries are quiet. */
    static final int MAX_TRIES = 3;
    static final long RETRY_TICKS = 100L;
    /** How far from a candidate spot a safe one may be found. */
    static final int SAFE_REACH = 3;

    static boolean tryAgain(int triesSoFar) {
        return triesSoFar < MAX_TRIES;
    }

    static final NamespacedKey MOBBIT = new NamespacedKey("mobbits", "mobbit");

    private final WaycavePlugin plugin;
    private final Predicate<World> flat;
    /** Where each player last stood safely in a world a pet may go to, this server run. */
    private final Map<UUID, Location> lastPlace = new HashMap<>();
    /** Lines for owners who were offline when their pet arrived, said when they next join this run. */
    private final Map<UUID, List<Component>> waiting = new HashMap<>();
    private final Map<UUID, Integer> tries = new HashMap<>();
    private final Set<UUID> said = new HashSet<>(), moving = new HashSet<>(), gaveUp = new HashSet<>();

    FlatFinds(WaycavePlugin plugin, Predicate<World> flat) {
        this.plugin = plugin;
        this.flat = flat;
    }

    /** A world a pet may be sent to: loaded, not flat, and not the cave, which turns visiting mobs back. */
    boolean acceptable(World w) {
        Settings s = plugin.settings();
        return w != null && Bukkit.getWorld(w.getUID()) != null && !flat.test(w) && (s == null || !w.getName().equals(s.stationWorld));
    }

    static Found facts(Mob mob) {
        UUID owner = mob instanceof Tameable t ? t.getOwnerUniqueId() : null; // tamed only: a lead or trust names no owner
        MobGuard.Facts g = MobGuard.facts(mob, Set.of());
        return new Found(mob.hasMetadata("NPC"), mob.getPersistentDataContainer().has(MOBBIT), mob instanceof Enemy, owner, g.owned(), g.named());
    }

    /** Deals with every mob in the list. Returns how many were cleared. */
    int handle(String world, List<Entity> entities) {
        int cleared = 0;
        for (Entity e : entities) {
            if (!(e instanceof Mob mob) || !mob.isValid() || moving.contains(mob.getUniqueId())) continue;
            Found f = facts(mob);
            Fate fate = fate(f);
            if (fate == Fate.SEND_PET && gaveUp.contains(mob.getUniqueId())) fate = Fate.KEEP_PET;
            switch (fate) {
                case KEEP_NPC -> once(mob, "Flat world " + world + " has another plugin's NPC (" + kind(mob) + "). NPCs aren't mobs, so it stays.");
                case WAYHAVEN -> {
                    mob.remove(); // Mobbits sees the body go and keeps the Mobbit in its owner's Wayhaven
                    plugin.getLogger().info("Flat world " + world + ": sent a Mobbit (" + kind(mob) + ") back to its owner's Wayhaven.");
                }
                case CLEAR -> {
                    dropHeld(mob);
                    mob.remove();
                    cleared++;
                }
                case KEEP_PET -> once(mob, "Flat world " + world + " has a " + kind(mob)
                    + " that may be someone's, but Waycave can't send it anywhere, so it was left where it is, safe. Move it by hand.");
                case SEND_PET -> {
                    moving.add(mob.getUniqueId());
                    Bukkit.getScheduler().runTask(plugin, () -> send(world, mob, f.owner())); // not inside a chunk event
                }
            }
        }
        return cleared;
    }

    /** What a cleared mob held, wore or carried is dropped where it stood, so nothing a player gave it is lost. */
    static void dropHeld(Mob mob) {
        Location at = mob.getLocation();
        // A horse's or llama's inventory first: it shares the saddle and body slots, so clearing it stops a double drop.
        if (mob instanceof InventoryHolder holder) {
            try {
                for (ItemStack item : holder.getInventory().getContents()) {
                    if (item != null && !item.getType().isAir()) at.getWorld().dropItemNaturally(at, item.clone());
                }
                holder.getInventory().clear();
            } catch (RuntimeException | LinkageError ignored) {
                // An inventory that can't be read: left as it is.
            }
        }
        EntityEquipment gear = mob.getEquipment();
        if (gear == null) return;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            try {
                if (!mob.canUseEquipmentSlot(slot)) continue;
                ItemStack item = gear.getItem(slot);
                if (item.getType().isAir()) continue;
                at.getWorld().dropItemNaturally(at, item.clone());
                gear.setItem(slot, null);
            } catch (RuntimeException | LinkageError ignored) {
                // A slot this mob or server can't read: nothing to drop from it.
            }
        }
    }

    private void send(String world, Mob pet, UUID ownerId) {
        if (!pet.isValid()) { done(pet); return; }
        Map<Place, Location> candidates = candidates(ownerId);
        // Load each candidate's chunk first, so the safety check reads real blocks without stalling the server.
        List<CompletableFuture<?>> loads = new ArrayList<>();
        for (Location at : candidates.values()) {
            if (at != null && acceptable(at.getWorld())) loads.add(at.getWorld().getChunkAtAsync(at));
        }
        CompletableFuture.allOf(loads.toArray(CompletableFuture[]::new)).whenComplete((ignored, err) ->
            Bukkit.getScheduler().runTask(plugin, () -> moveNow(world, pet, ownerId, candidates)));
    }

    private void moveNow(String world, Mob pet, UUID ownerId, Map<Place, Location> candidates) {
        if (!pet.isValid()) { done(pet); return; }
        Choice choice = choose(candidates, at -> acceptable(at.getWorld()) ? SafeSpots.safeNear(at, SAFE_REACH) : null);
        if (choice == null) {
            done(pet);
            once(pet, "Flat world " + world + " has a tamed " + kind(pet)
                + ", and there's no safe place outside flat worlds to send it, so it was left where it is, safe.");
            return;
        }
        pet.eject();
        pet.leaveVehicle();
        // The lead stays on until the pet has arrived, so it can't be dropped and lost in the flat world.
        pet.teleportAsync(choice.at()).whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (Boolean.TRUE.equals(ok)) arrived(world, pet, ownerId, choice);
            else failed(world, pet, ownerId);
        }));
    }

    private void arrived(String world, Mob pet, UUID ownerId, Choice choice) {
        done(pet);
        tries.remove(pet.getUniqueId());
        if (pet.isLeashed()) pet.setLeashHolder(null); // only now, beside its owner's place
        Component line = line(world, pet, choice);
        Player online = Bukkit.getPlayer(ownerId);
        if (line != null) {
            if (online != null) online.sendMessage(line);
            else waiting.computeIfAbsent(ownerId, k -> new ArrayList<>()).add(line);
        }
        plugin.getLogger().info("Flat world " + world + ": sent a tamed " + kind(pet) + " to " + where(choice)
            + (online == null ? "; its owner will be told when they next join." : "; its owner was told."));
    }

    /** A move that didn't happen: tried again quietly a few times, then the pet stays where it is, and nobody is told it moved. */
    private void failed(String world, Mob pet, UUID ownerId) {
        int n = tries.merge(pet.getUniqueId(), 1, Integer::sum);
        if (tryAgain(n) && pet.isValid()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> send(world, pet, ownerId), RETRY_TICKS);
            return;
        }
        done(pet);
        tries.remove(pet.getUniqueId());
        gaveUp.add(pet.getUniqueId());
        plugin.getLogger().warning("Flat world " + world + ": couldn't move a tamed " + kind(pet) + " after " + n
            + " tries, so it was left where it is, safe.");
    }

    private void done(Mob pet) {
        moving.remove(pet.getUniqueId());
    }

    private Map<Place, Location> candidates(UUID ownerId) {
        Map<Place, Location> c = new java.util.EnumMap<>(Place.class);
        Player online = Bukkit.getPlayer(ownerId);
        if (online != null) c.put(Place.WITH_YOU, online.getLocation());
        c.put(Place.LAST, lastPlace.get(ownerId));
        try {
            c.put(Place.RESPAWN, Bukkit.getOfflinePlayer(ownerId).getRespawnLocation());
        } catch (RuntimeException | LinkageError unreadable) {
            // no respawn point to offer
        }
        World main = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        if (main != null) c.put(Place.SPAWN, main.getSpawnLocation());
        return c;
    }

    private Component line(String world, Mob pet, Choice choice) {
        Settings s = plugin.settings();
        if (s == null) return null;
        String key = switch (choice.place()) {
            case WITH_YOU -> "flat-pet-with-you";
            case LAST -> "flat-pet-last-place";
            case RESPAWN -> "flat-pet-respawn";
            case SPAWN -> "flat-pet-spawn";
        };
        TagResolver tags = TagResolver.resolver(
            Placeholder.component("from", MiniMessage.miniMessage().deserialize(plugin.station().labelOf(world))),
            Placeholder.component("to", MiniMessage.miniMessage().deserialize(plugin.station().labelOf(choice.at().getWorld().getName()))));
        return s.message(key, tags, "pet", describe(pet));
    }

    private static String where(Choice c) {
        String w = c.at().getWorld().getName();
        return switch (c.place()) {
            case WITH_YOU -> "its owner in " + w;
            case LAST -> "its owner's last place in " + w;
            case RESPAWN -> "its owner's respawn point in " + w;
            case SPAWN -> "the spawn of " + w;
        };
    }

    /** "cat", or "cat Biscuit" when it has a name: for the owner's own chat line only, never the log. */
    static String describe(Mob mob) {
        String kind = kind(mob);
        Component name = mob.customName();
        String plain = name == null ? "" : PlainTextComponentSerializer.plainText().serialize(name).trim();
        return plain.isEmpty() ? kind : kind + " " + plain;
    }

    private static String kind(Mob mob) {
        return mob.getType().getKey().getKey().replace('_', ' ').toLowerCase(Locale.ROOT);
    }

    /** Said once per mob until restart, so a chunk loading again doesn't repeat it. */
    private void once(Entity e, String line) {
        if (said.add(e.getUniqueId())) plugin.getLogger().info(line);
    }

    /** Remembers where a player stood safely as they leave a world a pet may go to. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Location from = event.getFrom(), to = event.getTo();
        if (to != null && from.getWorld().equals(to.getWorld())) return;
        remember(event.getPlayer(), from);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        remember(event.getPlayer(), event.getPlayer().getLocation());
    }

    private void remember(Player player, Location at) {
        if (acceptable(at.getWorld()) && SafeSpots.safeToStand(at)) lastPlace.put(player.getUniqueId(), at.clone());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        List<Component> lines = waiting.remove(event.getPlayer().getUniqueId());
        if (lines == null) return;
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) lines.forEach(p::sendMessage); }, 40L);
    }
}
