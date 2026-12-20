package de.nickplugin;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Join, quit, respawn and world change: makes sure the modified profile is
 * sent to all observers again after these events.
 */
public final class PlayerListener implements Listener {

    private final NickPlugin plugin;
    private final NickManager manager;

    public PlayerListener(NickPlugin plugin, NickManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /**
     * LOWEST: the nick must be set before the server sends the join packets to the other
     * players. All stored nicks are also loaded at startup,
     * so the packet listener rewrites the profile in any case.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        manager.handleJoin(player);

        String nick = manager.getNick(player.getUniqueId());
        if (nick != null) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    plugin.send(player, "join-reminder", "nick", nick);
                }
            }, 20L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        manager.handleQuit(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        scheduleRefresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        scheduleRefresh(event.getPlayer());
    }

    private void scheduleRefresh(Player player) {
        // Wait briefly until the respawn / world change has been fully processed
        Bukkit.getScheduler().runTaskLater(plugin, () -> manager.refreshIfNicked(player), 3L);
    }
}
