package com.extantape.waycave;

import java.util.HashSet;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fox;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Ocelot;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityTeleportEvent;

/**
 * Keeps mobs from turning up in the cave. It only ever cancels something about to happen: a spawn, or a mob's trip in
 * from another world, which leaves the mob where it was. It never removes, kills or moves anything, and it never
 * touches what isn't a mob: players, armor stands, displays and interactions aren't looked at.
 *
 * <p>A hostile mob never comes in, however it's made: by the world, an egg, a spawner, a command or another plugin
 * (D371, D381: the cave is harm-free and never has hostile mobs). The only hostile mobs let in are the ones the server
 * chose, marked by a plugin named in cave.hostile-mobs-from (MobSquad's critters, and Citizens NPCs, by default).
 *
 * <p>Anything else it can't be sure about is let through and written to the log: another plugin's peaceful mob or
 * companion, an NPC, and any way of spawning it doesn't know.
 */
final class MobGuard implements Listener {
    /** ALLOW says nothing; LEAVE lets it be and logs it; BLOCK cancels the spawn or the trip. */
    enum Verdict { ALLOW, LEAVE, BLOCK }

    /**
     * What's known about a mob. owned: a player has tamed, leashed or befriended it. named: it has a name.
     * foreign: it carries another plugin's marks, or is an NPC. chosen: it carries a mark from a plugin named in
     * cave.hostile-mobs-from, so the server chose to have it.
     */
    record Facts(boolean hostile, boolean owned, boolean named, boolean foreign, boolean chosen) {
        Facts(boolean hostile, boolean owned, boolean named, boolean foreign) {
            this(hostile, owned, named, foreign, false);
        }
    }

    /** The ways of spawning that are the world's, an egg's, a spawner's or breeding's. Any other way isn't ours to stop. */
    static final Set<String> BLOCKED_SPAWNS = Set.of("NATURAL", "CHUNK_GEN", "JOCKEY", "MOUNT", "PATROL", "RAID", "REINFORCEMENTS",
        "VILLAGE_INVASION", "VILLAGE_DEFENSE", "NETHER_PORTAL", "LIGHTNING", "TRAP", "SLIME_SPLIT", "SILVERFISH_BLOCK",
        "SPAWNER", "TRIAL_SPAWNER", "SPAWNER_EGG", "DISPENSE_EGG", "EGG", "BREEDING");

    static Verdict spawn(String reason, Facts mob) {
        if (mob.hostile() && !mob.chosen()) return Verdict.BLOCK; // D381: never hostile, whoever makes it, named or not
        if (!BLOCKED_SPAWNS.contains(reason)) return Verdict.LEAVE; // a plugin's, a command's, or one we don't know
        if (mob.foreign()) return Verdict.LEAVE; // another plugin's, such as a critter: that plugin chose it
        if (mob.hostile()) return Verdict.BLOCK; // a name tag on a zombie egg doesn't make it safe for the cave
        if (mob.named() || mob.owned()) return Verdict.LEAVE;
        return Verdict.BLOCK;
    }

    /**
     * A mob on its way in from another world. Turning it back only cancels the trip, so it stays where it was, unharmed:
     * that's right for a hostile mob, a stray, and someone's pet alike. Another plugin's peaceful mob is that plugin's
     * to move, and so is a hostile one the server chose. Any other hostile mob is turned back, whoever sent it.
     */
    static Verdict arrival(Facts mob) {
        if (mob.hostile() && !mob.chosen()) return Verdict.BLOCK;
        return mob.foreign() ? Verdict.LEAVE : Verdict.BLOCK;
    }

    private final WaycavePlugin plugin;
    /** What's been logged already, so a spawner can't flood the console. */
    private final Set<String> logged = new HashSet<>();

    MobGuard(WaycavePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean cave(Location at) {
        CaveSafety safety = plugin.safety();
        return at != null && at.getWorld() != null && safety != null && at.getWorld().getName().equals(safety.world());
    }

    static Facts facts(Mob mob, Set<String> chosenFrom) {
        boolean owned = mob.isLeashed()
            || mob instanceof Tameable t && (t.isTamed() || t.getOwnerUniqueId() != null)
            || mob instanceof AbstractHorse h && h.getOwnerUniqueId() != null
            || mob instanceof Fox f && (f.getFirstTrustedPlayer() != null || f.getSecondTrustedPlayer() != null)
            || mob instanceof Ocelot o && o.isTrusting()
            || mob instanceof Allay a && a.getMemory(MemoryKey.LIKED_PLAYER) != null;
        boolean foreign = mob.hasMetadata("NPC") || !mob.getScoreboardTags().isEmpty()
            || mob.getPersistentDataContainer().getKeys().stream().anyMatch(k -> !k.getNamespace().equals("minecraft"));
        boolean chosen = mob.hasMetadata("NPC") && chosenFrom.contains("citizens")
            || mob.getPersistentDataContainer().getKeys().stream().anyMatch(k -> chosenFrom.contains(k.getNamespace()));
        return new Facts(mob instanceof Enemy, owned, mob.customName() != null, foreign, chosen);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !cave(event.getLocation())) return;
        String reason = event.getSpawnReason().name();
        Verdict verdict = spawn(reason, facts(mob, plugin.safety().hostileMobsFrom()));
        if (verdict == Verdict.BLOCK) event.setCancelled(true);
        note(verdict, mob, "spawn (" + reason + ")");
    }

    /** /tp and /execute, and anything else the server moves between worlds. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(EntityTeleportEvent event) {
        trip(event, event.getEntity(), event.getFrom(), event.getTo(), "teleport");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPortal(EntityPortalEvent event) {
        trip(event, event.getEntity(), event.getFrom(), event.getTo(), "portal");
    }

    private void trip(org.bukkit.event.Cancellable event, Entity entity, Location from, Location to, String how) {
        if (!(entity instanceof Mob mob) || !cave(to) || cave(from)) return;
        Verdict verdict = arrival(facts(mob, plugin.safety().hostileMobsFrom()));
        if (verdict == Verdict.BLOCK) event.setCancelled(true);
        note(verdict, mob, how);
    }

    private void note(Verdict verdict, Mob mob, String how) {
        if (verdict == Verdict.ALLOW || !logged.add(verdict + " " + mob.getType() + " " + how)) return;
        String what = mob.getType().getKey().getKey() + " " + how;
        plugin.getLogger().info(verdict == Verdict.BLOCK
            ? "Mob guard stopped a " + what + " into the Waycave. Nothing was removed. (Said once per kind until restart.)"
            : "Mob guard left a " + what + " into the Waycave alone: it may be a pet, a named mob, another plugin's, "
                + "or a hostile mob from a plugin in cave.hostile-mobs-from. "
                + "(Said once per kind until restart.)");
    }
}
