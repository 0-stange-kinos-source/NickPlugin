package de.nickplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Join, quit, death, respawn and world change:
 * - makes sure the modified profile is sent to all observers again after respawn / world change
 * - shows the nickname instead of the real name in join, quit and death messages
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
     * players. All stored nicks are also loaded at startup, so the packet listener
     * rewrites the profile in any case.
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

    /** HIGH: the join message is created before the nick is applied, so swap the name here. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onJoinMessage(PlayerJoinEvent event) {
        event.joinMessage(withNick(event.joinMessage(), event.getPlayer()));
    }

    /** HIGH: runs before MONITOR, where the nick may be removed when persist-nicks is false. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onQuitMessage(PlayerQuitEvent event) {
        event.quitMessage(withNick(event.quitMessage(), event.getPlayer()));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeathMessage(PlayerDeathEvent event) {
        Component message = event.deathMessage();
        if (message == null) {
            return;
        }
        message = withNick(message, event.getEntity());
        Player killer = event.getEntity().getKiller();
        if (killer != null) {
            message = withNick(message, killer);
        }
        event.deathMessage(message);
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

    /** Replaces the real name of the player with the nickname inside a message (if the player is nicked). */
    private Component withNick(Component message, Player player) {
        if (message == null) {
            return null;
        }
        String nick = manager.getNick(player.getUniqueId());
        if (nick == null) {
            return message;
        }
        return message.replaceText(TextReplacementConfig.builder()
                .matchLiteral(player.getName())
                .replacement(nick)
                .build());
    }

    private void scheduleRefresh(Player player) {
        // Wait briefly until the respawn / world change has been fully processed
        Bukkit.getScheduler().runTaskLater(plugin, () -> manager.refreshIfNicked(player), 3L);
    }
}
