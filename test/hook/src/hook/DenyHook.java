package hook;
import com.extantape.waycave.LandingService;
import com.extantape.waycave.WaycaveAccessEvent;
import com.extantape.waycave.WaycaveHandOverEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;
/**
 * Test-only plugin. Proves another plugin can veto a gate through the public event, and stands in for a OneBlock add-on
 * that takes players into its own world: it can handle the hand-over, ask for a landing spot, and send a
 * death in its world back to that spot. Everything it does is driven from the console, so each test turns it on.
 */
public final class DenyHook extends JavaPlugin implements Listener {
    private boolean handOver;          // handle hand-overs, or leave them for nobody
    private String respawnFrom;        // a death in this world respawns at landing(this world)
    private final Map<UUID, String> diedIn = new HashMap<>();
    private boolean forceRespawn;      // respawn from the server side, for bots whose respawn request can't get through

    @Override public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        // Vault is soft: the economy suites need it, the rebuild suites don't, and the small server may not have it.
        boolean vault = getServer().getPluginManager().isPluginEnabled("Vault");
        if (vault) FakeEconomy.register(this);
        getCommand("fakebalance").setExecutor((sender, c, l, a) -> {
            sender.sendMessage(vault ? "BALANCE " + a[0] + " " + FakeEconomy.balance(getServer().getOfflinePlayer(a[0])) : "BALANCE no Vault");
            return true;
        });
        // hookfault <step,step|off>: makes /gate rebuild steps fail on purpose (verify, putback, place, restore-place,
        // slow). Waycave honours the property only while this test-only plugin runs.
        getCommand("hookfault").setExecutor((sender, c, l, a) -> {
            if (a.length == 0 || a[0].equals("off")) System.clearProperty("waycave.test.rebuild-fault");
            else System.setProperty("waycave.test.rebuild-fault", a[0]);
            getLogger().info("HOOK fault " + System.getProperty("waycave.test.rebuild-fault", "off"));
            return true;
        });
        getCommand("hookhandover").setExecutor((sender, c, l, a) -> {
            handOver = a.length > 0 && a[0].equals("on");
            getLogger().info("HOOK handover " + handOver);
            return true;
        });
        getCommand("hookrespawn").setExecutor((sender, c, l, a) -> {
            respawnFrom = a.length > 0 && !a[0].equals("off") ? a[0] : null;
            getLogger().info("HOOK respawn " + respawnFrom);
            return true;
        });
        getCommand("hookforcerespawn").setExecutor((sender, c, l, a) -> {
            forceRespawn = a.length > 0 && a[0].equals("on");
            getLogger().info("HOOK forcerespawn " + forceRespawn);
            return true;
        });
        getCommand("hookkill").setExecutor((sender, c, l, a) -> {
            org.bukkit.entity.Player p = Bukkit.getPlayerExact(a[0]);
            getLogger().info("HOOK kill " + a[0] + (p == null ? " offline" : " health " + p.getHealth()));
            if (p != null) p.setHealth(0);
            return true;
        });
        // hookstep <player> <fromX> <fromY> <fromZ> <toX> <toY> <toZ>: the step a walking player's game would report,
        // for bots that can't walk (26.2 and 26.3). It announces the move the way the server does, then puts the
        // player there. Waycave sees a plain PlayerMoveEvent and checks the player exactly as it would a real step.
        getCommand("hookstep").setExecutor((sender, c, l, a) -> {
            org.bukkit.entity.Player p = Bukkit.getPlayerExact(a[0]);
            if (p == null) { getLogger().info("HOOK step " + a[0] + " offline"); return true; }
            Location from = new Location(p.getWorld(), Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]));
            Location to = new Location(p.getWorld(), Double.parseDouble(a[4]), Double.parseDouble(a[5]), Double.parseDouble(a[6]));
            Bukkit.getPluginManager().callEvent(new org.bukkit.event.player.PlayerMoveEvent(p, from, to));
            p.teleport(to);
            getLogger().info("HOOK step " + a[0] + " done");
            return true;
        });
        // hookspawn <world> <x> <y> <z> <entity type> <spawn reason> <plain|tame|tameby:<player>|named|plugin|mobbit|npc>: a real spawn through the
        // server, announced with that reason, the way an egg, a spawner, breeding or another plugin would.
        getCommand("hookspawn").setExecutor((sender, c, l, a) -> {
            World w = Bukkit.getWorld(a[0]);
            Location at = new Location(w, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]));
            at.getChunk().load();
            org.bukkit.entity.Entity e;
            // Some Paper versions throw when a listener cancels the spawn, instead of handing back a dead entity.
            try {
            e = w.spawnEntity(at, org.bukkit.entity.EntityType.valueOf(a[4]),
                org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.valueOf(a[5]), made -> {
                    made.setGravity(false);
                    if (made instanceof org.bukkit.entity.LivingEntity living) { living.setAI(false); living.setRemoveWhenFarAway(false); }
                    if (a[6].equals("tame") && made instanceof org.bukkit.entity.Tameable t) {
                        t.setOwner(getServer().getOfflinePlayer(UUID.fromString("00000000-0000-0000-0000-000000000001")));
                    }
                    if (a[6].startsWith("tameby:") && made instanceof org.bukkit.entity.Tameable t) {
                        t.setOwner(getServer().getOfflinePlayer(a[6].substring(7)));
                    }
                    if (a[6].equals("named")) made.customName(net.kyori.adventure.text.Component.text("Biscuit"));
                    if (a[6].equals("plugin")) made.getPersistentDataContainer().set(new org.bukkit.NamespacedKey(this, "mine"),
                        org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
                    // A Mobbit, marked the way Mobbits marks its own, so the cave's chosen-plugin rule is tested.
                    if (a[6].equals("mobbit")) made.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("mobbits", "mobbit"),
                        org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
                    if (a[6].equals("npc")) made.setMetadata("NPC", new org.bukkit.metadata.FixedMetadataValue(this, true));
                });
            } catch (RuntimeException refused) {
                getLogger().info("HOOK refused " + refused.getClass().getSimpleName() + ": " + refused.getMessage());
                return true;
            }
            getLogger().info("HOOK spawned " + e.getUniqueId() + " valid " + e.isValid());
            return true;
        });
        getCommand("hookfind").setExecutor((sender, c, l, a) -> {
            org.bukkit.entity.Entity e = Bukkit.getEntity(UUID.fromString(a[0]));
            // The world, then the block it's at, for a test that cares where a mob went.
            getLogger().info("HOOK find " + a[0] + " " + (e == null || !e.isValid() ? "gone" : e.getWorld().getName()
                + " at " + e.getLocation().getBlockX() + " " + e.getLocation().getBlockY() + " " + e.getLocation().getBlockZ()));
            return true;
        });
        getCommand("hooklanding").setExecutor((sender, c, l, a) -> {
            LandingService service = Bukkit.getServicesManager().load(LandingService.class);
            if (service == null) { getLogger().info("LANDING " + a[0] + " no-service"); return true; }
            Optional<Location> spot = service.landing(a[0]);
            getLogger().info("LANDING " + a[0] + " " + spot.map(s -> s.getWorld().getName() + " " + s.getX() + " " + s.getY() + " " + s.getZ()
                + " " + s.getYaw() + " " + s.getPitch()).orElse("none"));
            return true;
        });
    }
    @EventHandler public void on(WaycaveAccessEvent e) {
        if (e.getPlayer().getName().equals("hooky") && e.getDestination().equals(System.getProperty("waycave.test.deny", "meadow"))) e.setCancelled(true);
    }
    @EventHandler public void on(WaycaveHandOverEvent e) {
        boolean screenOpen = e.getPlayer().getOpenInventory().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING;
        getLogger().info("HANDOVER " + e.getPlayer().getName() + " gate " + e.getGateId() + " dest " + e.getDestination()
            + " handled-before " + e.isHandled() + " screen-open " + screenOpen + " will-handle " + handOver);
        if (!handOver) return;
        World world = Bukkit.getWorld(e.getDestination());
        if (world == null) return;
        e.setHandled(true);
        e.getPlayer().teleport(world.getSpawnLocation().add(0.5, 0, 0.5));
    }
    @EventHandler public void on(PlayerDeathEvent e) {
        diedIn.put(e.getPlayer().getUniqueId(), e.getPlayer().getWorld().getName());
        getLogger().info("DEATH " + e.getPlayer().getName() + " in " + e.getPlayer().getWorld().getName());
        if (forceRespawn) Bukkit.getScheduler().runTaskLater(this, () -> { if (e.getPlayer().isDead()) e.getPlayer().spigot().respawn(); }, 5L);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void on(PlayerRespawnEvent e) {
        String world = diedIn.remove(e.getPlayer().getUniqueId());
        getLogger().info("RESPAWNING " + e.getPlayer().getName() + " died in " + world + ", hook set for " + respawnFrom);
        if (respawnFrom == null || !respawnFrom.equals(world)) return;
        LandingService service = Bukkit.getServicesManager().load(LandingService.class);
        Optional<Location> spot = service == null ? Optional.empty() : service.landing(world);
        getLogger().info("RESPAWN " + e.getPlayer().getName() + " from " + world + " to " + spot.map(Location::toString).orElse("nowhere"));
        spot.ifPresent(e::setRespawnLocation);
    }
}
