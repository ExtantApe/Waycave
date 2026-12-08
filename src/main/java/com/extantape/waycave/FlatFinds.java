package com.extantape.waycave;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Allay;
import org.bukkit.entity.AnimalTamer;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fox;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * What happens to a mob found in a flat world as its chunk loads, or when the world is listed (owner, 2026-12-07:
 * "Remove all non-player mobs from flat worlds, but pets must never be lost").
 *
 * <ul>
 *   <li>Another plugin's NPC (Citizens) isn't a mob to the owner: it stays, and is logged.</li>
 *   <li>A Mobbit goes back to its owner's Wayhaven. Mobbits keeps every Mobbit in its own save, and takes one back
 *       whenever its body leaves the world, so removing the body loses nothing.</li>
 *   <li>A hostile mob, or one nobody owns, is cleared.</li>
 *   <li>A pet with a known owner (tamed, trusted, liked or on that player's lead) is sent to that owner's last acceptable
 *       place outside the flat world, with a chat line to the owner first.</li>
 *   <li>A pet whose owner can't be found (a named mob, one on a fence's lead), or with nowhere to go, stays where it
 *       is, safe in a world with no mobs, and is logged. Nothing that might be someone's is ever deleted.</li>
 * </ul>
 */
final class FlatFinds implements Listener {
    enum Fate { KEEP_NPC, WAYHAVEN, CLEAR, SEND_PET, KEEP_PET }

    /** What's known about a mob found in a flat world. owner is the player it belongs to, when that's known. */
    record Found(boolean npc, boolean mobbit, boolean hostile, UUID owner, boolean owned, boolean named) {}

    static Fate fate(Found f) {
        if (f.npc()) return Fate.KEEP_NPC;
        if (f.mobbit()) return Fate.WAYHAVEN;
        if (f.hostile()) return Fate.CLEAR;
        if (f.owner() != null) return Fate.SEND_PET;
        if (f.owned() || f.named()) return Fate.KEEP_PET;
        return Fate.CLEAR;
    }

    /** Where a pet goes, in order: beside its owner, where they last stood, their respawn point, the main world's spawn. */
    enum Place { WITH_YOU, LAST, RESPAWN, SPAWN }

    record Choice(Place place, Location at) {}

    /** The first candidate that's acceptable, or null. Candidates may be null. */
    static Choice choose(Map<Place, Location> candidates, Predicate<Location> acceptable) {
        for (Place p : Place.values()) {
            Location at = candidates.get(p);
            if (at != null && acceptable.test(at)) return new Choice(p, at);
        }
        return null;
    }

    static final NamespacedKey MOBBIT = new NamespacedKey("mobbits", "mobbit");

    private final WaycavePlugin plugin;
    private final Predicate<World> flat;
    /** Where each player last stood safely in a world a pet may go to, this server run. */
    private final Map<UUID, Location> lastPlace = new HashMap<>();
    /** Lines for owners who were offline when their pet was moved, said when they next join this run. */
    private final Map<UUID, List<Component>> waiting = new HashMap<>();
    private final Set<UUID> said = new java.util.HashSet<>(), moving = new java.util.HashSet<>();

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
        UUID owner = null;
        if (mob instanceof Tameable t && t.getOwnerUniqueId() != null) owner = t.getOwnerUniqueId();
        else if (mob instanceof Fox f && f.getFirstTrustedPlayer() instanceof AnimalTamer a) owner = a.getUniqueId();
        else if (mob instanceof Allay a && a.getMemory(MemoryKey.LIKED_PLAYER) != null) owner = a.getMemory(MemoryKey.LIKED_PLAYER);
        else if (mob.isLeashed() && mob.getLeashHolder() instanceof Player p) owner = p.getUniqueId();
        MobGuard.Facts g = MobGuard.facts(mob, Set.of());
        return new Found(mob.hasMetadata("NPC"), mob.getPersistentDataContainer().has(MOBBIT), mob instanceof Enemy, owner, g.owned(), g.named());
    }

    /** Deals with every mob in the list. Returns how many were cleared. */
    int handle(String world, List<Entity> entities) {
        int cleared = 0;
        for (Entity e : entities) {
            if (!(e instanceof Mob mob) || !mob.isValid() || moving.contains(mob.getUniqueId())) continue;
            Found f = facts(mob);
            switch (fate(f)) {
                case KEEP_NPC -> once(mob, "Flat world " + world + " has another plugin's NPC (" + kind(mob) + ") at " + at(mob)
                    + ". NPCs aren't mobs, so it stays.");
                case WAYHAVEN -> {
                    mob.remove(); // Mobbits sees the body go and keeps the Mobbit in its owner's Wayhaven
                    plugin.getLogger().info("Flat world " + world + ": sent a Mobbit (" + kind(mob) + ") back to its owner's Wayhaven.");
                }
                case CLEAR -> {
                    mob.remove();
                    cleared++;
                }
                case KEEP_PET -> once(mob, "Flat world " + world + " has a " + describe(mob) + " at " + at(mob)
                    + " that looks like someone's pet, but Waycave can't tell whose, so it was left where it is, safe. Move it by hand.");
                case SEND_PET -> {
                    moving.add(mob.getUniqueId());
                    Bukkit.getScheduler().runTask(plugin, () -> send(world, mob, f.owner())); // not inside a chunk event
                }
            }
        }
        return cleared;
    }

    private void send(String world, Mob pet, UUID ownerId) {
        if (!pet.isValid()) { moving.remove(pet.getUniqueId()); return; }
        Choice choice = choose(candidates(ownerId), at -> acceptable(at.getWorld()));
        OfflinePlayer owner = Bukkit.getOfflinePlayer(ownerId);
        String who = owner.getName() != null ? owner.getName() : ownerId.toString();
        if (choice == null) {
            moving.remove(pet.getUniqueId());
            once(pet, "Flat world " + world + " has " + who + "'s " + describe(pet) + " at " + at(pet)
                + ", and there's nowhere outside flat worlds to send it, so it was left where it is, safe.");
            return;
        }
        Component line = line(world, pet, choice);
        Player online = owner.getPlayer();
        if (line != null) {
            if (online != null) online.sendMessage(line);
            else waiting.computeIfAbsent(ownerId, k -> new ArrayList<>()).add(line);
        }
        if (pet.isLeashed()) pet.setLeashHolder(null);
        pet.eject();
        pet.leaveVehicle();
        pet.teleportAsync(choice.at()).whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            moving.remove(pet.getUniqueId());
            if (Boolean.TRUE.equals(ok)) {
                plugin.getLogger().info("Flat world " + world + ": sent " + who + "'s " + describe(pet) + " to " + where(choice)
                    + " at " + at(choice.at()) + (online == null ? " (they'll be told when they next join)" : "") + ".");
            } else {
                plugin.getLogger().warning("Flat world " + world + ": couldn't move " + who + "'s " + describe(pet) + " at " + at(pet)
                    + ", so it was left where it is, safe.");
            }
        }));
    }

    private Map<Place, Location> candidates(UUID ownerId) {
        Map<Place, Location> c = new java.util.EnumMap<>(Place.class);
        Player online = Bukkit.getPlayer(ownerId);
        if (online != null && SafeSpots.safeToStand(online.getLocation())) c.put(Place.WITH_YOU, online.getLocation());
        c.put(Place.LAST, lastPlace.get(ownerId));
        try {
            c.put(Place.RESPAWN, Bukkit.getOfflinePlayer(ownerId).getRespawnLocation());
        } catch (RuntimeException | LinkageError unreadable) {
            // no respawn point to offer
        }
        World main = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        if (main != null) c.put(Place.SPAWN, main.getSpawnLocation().toCenterLocation());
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

    private String where(Choice c) {
        String w = c.at().getWorld().getName();
        return switch (c.place()) {
            case WITH_YOU -> "its owner in " + w;
            case LAST -> "its owner's last place in " + w;
            case RESPAWN -> "its owner's respawn point in " + w;
            case SPAWN -> "the spawn of " + w;
        };
    }

    /** "cat", or "cat Biscuit" when it has a name. */
    static String describe(Mob mob) {
        String kind = kind(mob);
        Component name = mob.customName();
        String plain = name == null ? "" : PlainTextComponentSerializer.plainText().serialize(name).trim();
        return plain.isEmpty() ? kind : kind + " " + plain;
    }

    private static String kind(Mob mob) {
        return mob.getType().getKey().getKey().replace('_', ' ').toLowerCase(Locale.ROOT);
    }

    private static String at(Entity e) {
        return at(e.getLocation());
    }

    private static String at(Location l) {
        return l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ();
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
