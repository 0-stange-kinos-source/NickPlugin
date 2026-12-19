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
 * Join, Quit, Respawn und Weltwechsel: sorgt dafuer, dass das modifizierte Profil
 * nach diesen Ereignissen erneut an alle Beobachter gesendet wird.
 */
public final class PlayerListener implements Listener {

    private final NickPlugin plugin;
    private final NickManager manager;

    public PlayerListener(NickPlugin plugin, NickManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /**
     * LOWEST: Der Nick muss gesetzt sein, bevor der Server die Join-Pakete an die anderen
     * Spieler verteilt. Alle gespeicherten Nicks sind ausserdem schon beim Start geladen,
     * der Paket-Listener schreibt das Profil also in jedem Fall um.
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
        // Kurz warten, bis Respawn bzw. Weltwechsel fertig verarbeitet sind
        Bukkit.getScheduler().runTaskLater(plugin, () -> manager.refreshIfNicked(player), 3L);
    }
}
