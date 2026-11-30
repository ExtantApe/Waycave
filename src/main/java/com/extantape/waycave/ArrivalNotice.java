package com.extantape.waycave;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Stepping out of a gate says where you are: the world's friendly name as a title, and one chat line. It's said once per
 * trip, when the player reaches the world the gate leads to, whoever carried them there: Waycave, or the world's own
 * plugin at a hand-over gate.
 */
final class ArrivalNotice implements Listener {
    /** A trip that hasn't arrived by now is forgotten, so a later visit another way says nothing. */
    static final long WAIT_MS = 30_000;
    /** A moment after arriving, so the words aren't lost behind the loading screen. */
    private static final long SAY_AFTER_TICKS = 15;

    record Trip(String world, long since) {
        boolean arrived(String now, long time) {
            return world.equals(now) && time - since <= WAIT_MS;
        }
    }

    private final WaycavePlugin plugin;
    private final Map<UUID, Trip> trips = new HashMap<>();

    ArrivalNotice(WaycavePlugin plugin) {
        this.plugin = plugin;
    }

    /** A player walked into a gate that leads to this world. */
    void expect(Player player, String world) {
        trips.put(player.getUniqueId(), new Trip(world, System.currentTimeMillis()));
    }

    /** The trip failed, or went nowhere. */
    void forget(UUID id) {
        trips.remove(id);
    }

    /** Says it if this player has just reached where their gate leads. */
    void check(Player player) {
        Trip trip = trips.get(player.getUniqueId());
        if (trip == null || !trip.arrived(player.getWorld().getName(), System.currentTimeMillis())) return;
        trips.remove(player.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && player.getWorld().getName().equals(trip.world())) say(player, trip.world());
        }, SAY_AFTER_TICKS);
    }

    private void say(Player player, String world) {
        Settings s = plugin.settings();
        boolean cave = world.equals(s.stationWorld);
        TagResolver name = Placeholder.component("world", MiniMessage.miniMessage().deserialize(plugin.station().labelOf(world)));
        Component title = s.message(cave ? "arrive-cave-title" : "arrive-title", name);
        Component subtitle = s.message(cave ? "arrive-cave-subtitle" : "arrive-subtitle", name);
        if (title != null || subtitle != null) {
            player.showTitle(Title.title(title == null ? Component.empty() : title, subtitle == null ? Component.empty() : subtitle,
                Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(2500), Duration.ofMillis(750))));
        }
        Component chat = s.message(cave ? "arrive-cave-chat" : "arrive-chat", name);
        // On a first visit the welcome opens with the same greeting: say it once.
        if (chat != null && !(cave && plugin.arrival().justSaid(player.getUniqueId(), chat))) player.sendMessage(chat);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent event) {
        check(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        trips.remove(event.getPlayer().getUniqueId());
    }
}
