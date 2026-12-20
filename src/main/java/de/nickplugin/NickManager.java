package de.nickplugin;

import net.kyori.adventure.text.Component;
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
 * Manages all nicknames. The packet listener only reads from {@link #getNick(UUID)}
 * (thread-safe, because the listener runs on Netty threads).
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
    /** UUID -> real name (for /nick list and resetting offline players) */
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
    // Set / reset nicknames (main thread only)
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
            // Two players with the same display name would be confusing -> always forbidden
            return new Outcome(Status.NAME_IN_USE_BY_NICK, name);
        }

        if (!bypassBlacklist && isBlacklisted(lower)) {
            return new Outcome(Status.BLACKLISTED, name);
        }

        apply(target, name);
        return new Outcome(Status.SUCCESS, name);
    }

    /** Generates a guaranteed unused random name and applies it. */
    public synchronized String setRandom(Player target) {
        String nick = generator.generate(candidate -> isFreeForRandom(candidate.toLowerCase(Locale.ROOT)));
        apply(target, nick);
        return nick;
    }

    /** @return true if the player was nicked. */
    public synchronized boolean reset(Player target) {
        UUID id = target.getUniqueId();
        String old = nicks.remove(id);
        if (old == null) {
            return false;
        }
        owners.remove(old.toLowerCase(Locale.ROOT), id);
        realNames.remove(id);

        // Clear the maps first, then refresh: the listener now sends the real name again
        target.displayName(null);
        target.playerListName(null);
        saveStored();
        refresh(target);
        return true;
    }

    /** Removes a stored nick of a player who is currently offline. */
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
    // Live refresh without relogging
    // ------------------------------------------------------------------

    /**
     * Forces all observers to reload the player:
     * hidePlayer -> (wenige Ticks) -> showPlayer.
     * Paper then sends PlayerInfoRemove + entity destroy, followed by PlayerInfoUpdate + spawn.
     * The outgoing PlayerInfoUpdate is rewritten to the nick by the {@link NickPacketListener},
     * so the name tag above the head changes immediately.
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
        for (Player observer : Bukkit.getOnlinePlayers()) {
            if (observer.getUniqueId().equals(target.getUniqueId()) || !observer.canSee(target)) {
                continue; // e.g. hidden by a vanish plugin: do not touch
            }
            observer.hidePlayer(plugin, target);
            hiddenFrom.add(observer);
        }
        if (hiddenFrom.isEmpty()) {
            return;
        }

        if (plugin.isDebug()) {
            plugin.getLogger().info("[debug] Refreshing " + target.getName() + " for " + hiddenFrom.size() + " observer(s)");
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
        }, plugin.refreshDelayTicks());
    }

    /** For respawn / world change: send the profile to everyone again. */
    public void refreshIfNicked(Player player) {
        if (player.isOnline() && isNicked(player)) {
            refresh(player);
        }
    }

    /** On shutdown: make still-hidden players visible again. */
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
            // The plugin is already marked as disabled during shutdown - Bukkit then restores visibility itself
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
                plugin.getLogger().warning("Skipped invalid entry in nicks.yml: " + key);
            }
        }
        if (!nicks.isEmpty()) {
            plugin.getLogger().info(nicks.size() + " stored nicknames loaded.");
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
            plugin.getLogger().warning("Could not save nicks.yml: " + ex.getMessage());
        }
    }
}
