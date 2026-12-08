package com.extantape.waycave;

import java.util.List;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;

/**
 * How players play in a flat world (owner, 2026-12-07, K1126): "Always creative", player-vs-player damage "Off -- cant
 * break bedrock at bottom though". In each flat world:
 *
 * <ul>
 *   <li>Everyone plays in creative, set once Multiverse has set the world's own mode, on the way in and at join, and a
 *       change to any other mode is refused. A player with waycave.admin.keepmode keeps the mode they have. On the way
 *       out nothing is given back: the next world's own mode applies (Multiverse's when it sets one, otherwise that
 *       world's mode, and the server's default if nobody sets one).</li>
 *   <li>No player is hurt by anything another entity does. There are no mobs in a flat world, so every such hit comes
 *       from a player: a blow, an arrow, a trident, a potion, TNT or a crystal they set off. Block explosions (a
 *       respawn anchor) are refused too, and so are being set on fire by an entity and harmful effects from a thrown
 *       potion, a cloud or a tipped arrow. Fire or lava a player places isn't traced back to them; creative mode keeps
 *       players safe from it.</li>
 *   <li>The bottom layer of the world (bedrock, in both Waycave's ground and the classic flat world) can't be broken,
 *       by anyone, admins included: not by hand, an explosion, a piston, fire or an entity. Admins' /setblock and /fill
 *       still work, since they don't break blocks the way a player does.</li>
 * </ul>
 */
final class FlatPlay implements Listener {
    /** Keeps a player's own game mode in a flat world, as in the cave. Off by default, and waycave.admin doesn't grant it. */
    static final String KEEP_MODE = CaveHaven.KEEP_MODE;

    /** The game mode a player in a flat world should be put in, or null to leave them as they are. */
    static GameMode inFlat(GameMode current, boolean keepMode) {
        return keepMode || current == GameMode.CREATIVE ? null : GameMode.CREATIVE;
    }

    /** Whether a change of game mode for a player in a flat world is refused. */
    static boolean refusesChange(GameMode to, boolean keepMode) {
        return !keepMode && to != GameMode.CREATIVE;
    }

    /**
     * The game mode for a player who has just left a flat world for one that isn't, or null to leave them alone.
     * current: their mode now. enforced: the mode Multiverse will set there (null when it leaves them alone). worldMode:
     * that world's own mode (null if nobody sets one). Only the creative this class gave them is taken away: Multiverse
     * wins when it sets a mode, and otherwise they get the world's mode or the server's default.
     */
    static GameMode onLeave(GameMode current, boolean keepMode, GameMode enforced, GameMode worldMode, GameMode serverDefault) {
        if (keepMode || enforced != null || current != GameMode.CREATIVE) return null;
        GameMode to = worldMode != null ? worldMode : serverDefault;
        return to == null || to == GameMode.CREATIVE ? null : to;
    }

    /** Whether a hit to a player in a flat world is refused: anything an entity does, and any block explosion. */
    static boolean refusesHit(boolean byEntity, EntityDamageEvent.DamageCause cause) {
        return byEntity || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION;
    }

    /** Whether an effect given to a player in a flat world is refused: a harmful one that came from a thrown or shot thing. */
    static boolean refusesEffect(EntityPotionEffectEvent.Cause cause, PotionEffectTypeCategory category) {
        boolean thrown = cause == EntityPotionEffectEvent.Cause.POTION_SPLASH || cause == EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD
            || cause == EntityPotionEffectEvent.Cause.ARROW;
        return thrown && category == PotionEffectTypeCategory.HARMFUL;
    }

    /** Whether a block at height y is in the world's bottom layer, which can't be broken in a flat world. */
    static boolean isFloor(int y, int minY) {
        return y <= minY;
    }

    private final WaycavePlugin plugin;
    private final Predicate<World> flat;

    FlatPlay(WaycavePlugin plugin, Predicate<World> flat) {
        this.plugin = plugin;
        this.flat = flat;
    }

    private boolean flat(World world) {
        return world != null && flat.test(world);
    }

    private boolean floor(Block block) {
        return block != null && flat(block.getWorld()) && isFloor(block.getY(), block.getWorld().getMinHeight());
    }

    private static boolean keepsMode(Player player) {
        return player.hasPermission(KEEP_MODE);
    }

    /** Ticks to wait so Multiverse's own game mode has been set first. */
    private long afterWorldManager() {
        Worlds worlds = plugin.worlds();
        return (worlds == null ? 0 : worlds.modeDelay()) + 1L;
    }

    /** At start-up and after a reload: everyone already in a flat world is put in creative. */
    void apply(World world) {
        if (!flat(world)) return;
        for (Player player : world.getPlayers()) settleInside(player);
    }

    private void settleInside(Player player) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || !flat(player.getWorld())) return;
            GameMode to = inFlat(player.getGameMode(), keepsMode(player));
            if (to != null) player.setGameMode(to);
        }, afterWorldManager());
    }

    private void settleOutside(Player player) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            World world = player.getWorld();
            if (!player.isOnline() || flat(world) || cave(world)) return; // the cave sets its own mode
            Worlds worlds = plugin.worlds();
            GameMode enforced = worlds == null ? null : worlds.enforcedMode(player, world);
            GameMode worldMode = worlds == null ? null : worlds.worldMode(world);
            GameMode to = onLeave(player.getGameMode(), keepsMode(player), enforced, worldMode, Bukkit.getDefaultGameMode());
            if (to != null) player.setGameMode(to);
        }, afterWorldManager() + 1L); // after Multiverse, so a mode it set is seen
    }

    private boolean cave(World world) {
        CaveSafety safety = plugin.safety();
        return world != null && safety != null && world.getName().equals(safety.world());
    }

    // ---- Creative ----

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        boolean into = flat(player.getWorld()), from = flat(event.getFrom());
        if (into) settleInside(player);
        else if (from) settleOutside(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (flat(event.getPlayer().getWorld())) settleInside(event.getPlayer());
    }

    /** An admin's /gamemode, Multiverse or another plugin can't take a player in a flat world out of creative. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        if (!flat(player.getWorld()) || !refusesChange(event.getNewGameMode(), keepsMode(player))) return;
        event.setCancelled(true);
        plugin.getLogger().info(player.getName() + " stays in creative mode: flat worlds are always creative. A player with "
            + KEEP_MODE + " keeps their own game mode there.");
    }

    // ---- No player hurts another ----

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !flat(player.getWorld())) return;
        if (refusesHit(event instanceof EntityDamageByEntityEvent, event.getCause())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSetOnFire(EntityCombustByEntityEvent event) {
        if (event.getEntity() instanceof Player player && flat(player.getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent event) {
        PotionEffect effect = event.getNewEffect();
        if (effect == null || !(event.getEntity() instanceof Player player) || !flat(player.getWorld())) return;
        if (refusesEffect(event.getCause(), effect.getType().getCategory())) event.setCancelled(true);
    }

    // ---- The bottom layer stays ----

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (floor(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        keepFloor(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        keepFloor(event.blockList());
    }

    private void keepFloor(List<Block> blocks) {
        blocks.removeIf(this::floor);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonPush(BlockPistonExtendEvent event) {
        if (event.getBlocks().stream().anyMatch(this::floor)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonPull(BlockPistonRetractEvent event) {
        if (event.getBlocks().stream().anyMatch(this::floor)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (floor(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChangesBlock(EntityChangeBlockEvent event) {
        if (floor(event.getBlock())) event.setCancelled(true);
    }
}
