package de.nickplugin;

import net.kyori.adventure.text.Component;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Verwaltet alle Nicknames. Der Paket-Listener liest nur aus {@link #getNick(UUID)}
 * (thread-sicher, da der Listener auf Netty-Threads laeuft).
 */
public final class NickManager {

    public enum Status {
        SUCCESS,
        INVALID_FORMAT,
        OWN_REAL_NAME,
        NAME_IN_USE_BY_NICK,
        BLACKLISTED
    }

    public record Outcome(Status status, String nick) {
    }

    public record Entry(UUID uuid, String realName, String nick, boolean online) {
    }

    private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9_]{3,16}$");

    private final NickPlugin plugin;
    private final UsedNameRegistry usedNames;
    private final NameGenerator generator;
    private final File storageFile;

    /** UUID -> Nickname */
    private final Map<UUID, String> nicks = new ConcurrentHashMap<>();
    /** UUID -> echter Name (fuer /nick list und das Zuruecksetzen offline) */
    private final Map<UUID, String> realNames = new ConcurrentHashMap<>();
    /** Nickname (klein) -> UUID des Besitzers */
    private final Map<String, UUID> owners = new ConcurrentHashMap<>();

    private final AtomicInteger pendingRefreshes = new AtomicInteger();

    public NickManager(NickPlugin plugin, UsedNameRegistry usedNames, NameGenerator generator) {
        this.plugin = plugin;
        this.usedNames = usedNames;
        this.generator = generator;
        this.storageFile = new File(plugin.getDataFolder(), "nicks.yml");
    }

    // ------------------------------------------------------------------
    // Abfragen
    // ------------------------------------------------------------------

    public static boolean isValidName(String name) {
        return name != null && VALID.matcher(name).matches();
    }

    public String getNick(UUID uuid) {
        return nicks.get(uuid);
    }

    public boolean isNicked(Player player) {
        return nicks.containsKey(player.getUniqueId());
    }

    public boolean hideRealSkin() {
        return plugin.hideRealSkin();
    }

    public List<Entry> listEntries() {
        List<Entry> result = new ArrayList<>();
        for (Map.Entry<UUID, String> e : nicks.entrySet()) {
            String real = realNames.getOrDefault(e.getKey(), "?");
            result.add(new Entry(e.getKey(), real, e.getValue(), Bukkit.getPlayer(e.getKey()) != null));
        }
        result.sort(Comparator.comparing(entry -> entry.realName().toLowerCase(Locale.ROOT)));
        return result;
    }

    // ------------------------------------------------------------------
    // Nick setzen / zuruecksetzen (nur Hauptthread)
    // ------------------------------------------------------------------

    /** Setzt einen frei gewaehlten Nick. */
    public synchronized Outcome setNick(Player target, String name, boolean bypassBlacklist) {
        if (!isValidName(name)) {
            return new Outcome(Status.INVALID_FORMAT, name);
        }
        String lower = name.toLowerCase(Locale.ROOT);

        if (lower.equals(target.getName().toLowerCase(Locale.ROOT))) {
            return new Outcome(Status.OWN_REAL_NAME, name);
        }

        UUID owner = owners.get(lower);
        if (owner != null && !owner.equals(target.getUniqueId())) {
            // Zwei Spieler mit identischem Anzeigenamen waeren verwirrend -> immer verboten
            return new Outcome(Status.NAME_IN_USE_BY_NICK, name);
        }

        if (!bypassBlacklist && isBlacklisted(lower)) {
            return new Outcome(Status.BLACKLISTED, name);
        }

        apply(target, name);
        return new Outcome(Status.SUCCESS, name);
    }

    /** Erzeugt einen garantiert unbenutzten Zufallsnamen und setzt ihn. */
    public synchronized String setRandom(Player target) {
        String nick = generator.generate(candidate -> isFreeForRandom(candidate.toLowerCase(Locale.ROOT)));
        apply(target, nick);
        return nick;
    }

    /** @return true, wenn der Spieler genickt war. */
    public synchronized boolean reset(Player target) {
        UUID id = target.getUniqueId();
        String old = nicks.remove(id);
        if (old == null) {
            return false;
        }
        owners.remove(old.toLowerCase(Locale.ROOT), id);
        realNames.remove(id);

        // Erst die Maps leeren, dann refreshen: der Listener sendet nun wieder den echten Namen
        target.displayName(null);
        target.playerListName(null);
        saveStored();
        refresh(target);
        return true;
    }

    /** Entfernt einen gespeicherten Nick eines Spielers, der gerade offline ist. */
    public synchronized String resetOffline(String realName) {
        for (Map.Entry<UUID, String> entry : realNames.entrySet()) {
            UUID id = entry.getKey();
            if (entry.getValue().equalsIgnoreCase(realName) && Bukkit.getPlayer(id) == null) {
                String old = nicks.remove(id);
                realNames.remove(id);
                if (old != null) {
                    owners.remove(old.toLowerCase(Locale.ROOT), id);
                    saveStored();
                    return old;
                }
            }
        }
        return null;
    }

    private boolean isBlacklisted(String lowerName) {
        return usedNames.contains(lowerName) || Bukkit.getPlayerExact(lowerName) != null;
    }

    private boolean isFreeForRandom(String lowerName) {
        return !usedNames.contains(lowerName)
                && !owners.containsKey(lowerName)
                && Bukkit.getPlayerExact(lowerName) == null;
    }

    private void apply(Player target, String nick) {
        UUID id = target.getUniqueId();
        String old = nicks.put(id, nick);
        if (old != null) {
            owners.remove(old.toLowerCase(Locale.ROOT), id);
        }
        owners.put(nick.toLowerCase(Locale.ROOT), id);
        realNames.put(id, target.getName());

        applyDisplayNames(target, nick);
        saveStored();
        refresh(target);
    }

    private void applyDisplayNames(Player player, String nick) {
        Component component = Component.text(nick);
        player.displayName(component);
        player.playerListName(component);
    }

    // ------------------------------------------------------------------
    // Join / Quit
    // ------------------------------------------------------------------

    public void handleJoin(Player player) {
        usedNames.add(player.getName());

        UUID id = player.getUniqueId();
        String nick = nicks.get(id);
        if (nick == null) {
            return;
        }
        realNames.put(id, player.getName());
        applyDisplayNames(player, nick);
    }

    public void handleQuit(Player player) {
        if (plugin.persistNicks()) {
            return;
        }
        UUID id = player.getUniqueId();
        String old = nicks.remove(id);
        if (old != null) {
            owners.remove(old.toLowerCase(Locale.ROOT), id);
        }
        realNames.remove(id);
    }

    // ------------------------------------------------------------------
    // Live-Refresh ohne Relog
    // ------------------------------------------------------------------

    /**
     * Zwingt alle Beobachter, den Spieler neu zu laden:
     * hidePlayer -> (wenige Ticks) -> showPlayer.
     * Paper sendet dabei PlayerInfoRemove + Entity-Destroy und danach PlayerInfoUpdate + Spawn.
     * Das ausgehende PlayerInfoUpdate wird vom {@link NickPacketListener} auf den Nick umgeschrieben,
     * dadurch springt der Nametag ueber dem Kopf sofort um.
     */
       public void refresh(Player target) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> refresh(target));
            return;
        }
        if (!target.isOnline()) {
            return;
        }

        List<Player> hiddenFrom = new ArrayList<>();
        WrapperPlayServerPlayerInfoRemove removePacket = new WrapperPlayServerPlayerInfoRemove(target.getUniqueId());

        for (Player observer : Bukkit.getOnlinePlayers()) {
            if (observer.getUniqueId().equals(target.getUniqueId()) || !observer.canSee(target)) {
                continue;
            }
            observer.hidePlayer(plugin, target);
            PacketEvents.getAPI().getPlayerManager().sendPacket(observer, removePacket);
            hiddenFrom.add(observer);
        }
        if (hiddenFrom.isEmpty()) {
            return;
        }

        pendingRefreshes.incrementAndGet();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pendingRefreshes.decrementAndGet();
            if (!target.isOnline()) {
                return;
            }
            for (Player observer : hiddenFrom) {
                if (observer.isOnline()) {
                    observer.showPlayer(plugin, target);
                }
            }
        }, Math.max(2L, plugin.refreshDelayTicks()));
    }

    /** Fuer Respawn / Weltwechsel: Profil erneut an alle senden. */
    public void refreshIfNicked(Player player) {
        if (player.isOnline() && isNicked(player)) {
            refresh(player);
        }
    }

    /** Beim Abschalten: noch versteckte Spieler wieder sichtbar machen. */
    public void shutdown() {
        if (pendingRefreshes.get() <= 0) {
            return;
        }
        try {
            for (Player a : Bukkit.getOnlinePlayers()) {
                for (Player b : Bukkit.getOnlinePlayers()) {
                    if (!a.equals(b)) {
                        a.showPlayer(plugin, b);
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Plugin ist beim Abschalten bereits als deaktiviert markiert - dann loest Bukkit die Sichtbarkeit selbst
        }
    }

    // ------------------------------------------------------------------
    // Persistenz (nicks.yml)
    // ------------------------------------------------------------------

    public synchronized void loadStored() {
        if (!plugin.persistNicks() || !storageFile.isFile()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(storageFile);
        ConfigurationSection section = yaml.getConfigurationSection("nicks");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            try {
                UUID id = UUID.fromString(key);
                String nick = section.getString(key + ".nick");
                String real = section.getString(key + ".name", "?");
                if (!isValidName(nick)) {
                    continue;
                }
                nicks.put(id, nick);
                realNames.put(id, real);
                owners.put(nick.toLowerCase(Locale.ROOT), id);
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning("Ungueltiger Eintrag in nicks.yml uebersprungen: " + key);
            }
        }
        if (!nicks.isEmpty()) {
            plugin.getLogger().info(nicks.size() + " gespeicherte Nicknames geladen.");
        }
    }

    private synchronized void saveStored() {
        if (!plugin.persistNicks()) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, String> entry : nicks.entrySet()) {
            String base = "nicks." + entry.getKey();
            yaml.set(base + ".nick", entry.getValue());
            yaml.set(base + ".name", realNames.getOrDefault(entry.getKey(), "?"));
        }
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(storageFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("nicks.yml konnte nicht gespeichert werden: " + ex.getMessage());
        }
    }
}
