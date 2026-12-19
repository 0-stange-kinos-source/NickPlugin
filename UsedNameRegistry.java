package de.nickplugin;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sammelt ALLE Namen, die jemals auf dem Server waren (Blacklist).
 * Quellen: eigene Datei used_names.json, Bukkit.getOfflinePlayers(), usercache.json
 * sowie jeder Spieler, der joint. Pruefung in O(1) ueber ein HashSet (alles kleingeschrieben).
 */
public final class UsedNameRegistry {

    private final NickPlugin plugin;
    private final File file;
    private final Set<String> names = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private final Object ioLock = new Object();

    public UsedNameRegistry(NickPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "used_names.json");
    }

    /** Laedt used_names.json (falls vorhanden). */
    public void load() {
        if (!file.isFile()) {
            return;
        }
        synchronized (ioLock) {
            try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
                JsonElement root = JsonParser.parseReader(reader);
                if (root != null && root.isJsonArray()) {
                    for (JsonElement element : root.getAsJsonArray()) {
                        if (element.isJsonPrimitive()) {
                            names.add(element.getAsString().toLowerCase(Locale.ROOT));
                        }
                    }
                }
            } catch (Exception ex) {
                plugin.getLogger().warning("used_names.json konnte nicht gelesen werden: " + ex.getMessage());
            }
        }
    }

    /** Gleicht mit OfflinePlayer-Daten, usercache.json und aktuell Online-Spielern ab. */
    public void seedFromServer() {
        int before = names.size();

        try {
            for (OfflinePlayer offline : Bukkit.getOfflinePlayers()) {
                String name = offline.getName();
                if (name != null) {
                    add(name);
                }
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("OfflinePlayer-Daten konnten nicht gelesen werden: " + ex.getMessage());
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            add(online.getName());
        }

        seedFromUserCache(new File("usercache.json"));
        File alternative = new File(Bukkit.getWorldContainer(), "usercache.json");
        seedFromUserCache(alternative);

        int added = names.size() - before;
        if (added > 0) {
            plugin.getLogger().info(added + " neue Spielernamen in die Blacklist uebernommen.");
            saveIfDirty();
        }
    }

    private void seedFromUserCache(File cacheFile) {
        if (!cacheFile.isFile()) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(cacheFile.toPath(), StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (root == null || !root.isJsonArray()) {
                return;
            }
            for (JsonElement element : root.getAsJsonArray()) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject object = element.getAsJsonObject();
                JsonElement name = object.get("name");
                if (name != null && name.isJsonPrimitive()) {
                    add(name.getAsString());
                }
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("usercache.json konnte nicht gelesen werden: " + ex.getMessage());
        }
    }

    /** @return true, wenn der Name neu aufgenommen wurde. */
    public boolean add(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        boolean added = names.add(name.toLowerCase(Locale.ROOT));
        if (added) {
            dirty.set(true);
        }
        return added;
    }

    /** Case-insensitive Pruefung in O(1). */
    public boolean contains(String name) {
        return name != null && names.contains(name.toLowerCase(Locale.ROOT));
    }

    public int size() {
        return names.size();
    }

    /** Schreibt die Datei nur, wenn sich etwas geaendert hat. Darf auch async laufen. */
    public void saveIfDirty() {
        if (!dirty.compareAndSet(true, false)) {
            return;
        }
        synchronized (ioLock) {
            try {
                File folder = file.getParentFile();
                if (folder != null) {
                    folder.mkdirs();
                }
                List<String> sorted = new ArrayList<>(names);
                Collections.sort(sorted);
                JsonArray array = new JsonArray();
                for (String name : sorted) {
                    array.add(name);
                }
                Path temp = file.toPath().resolveSibling(file.getName() + ".tmp");
                Files.writeString(temp, new GsonBuilder().create().toJson(array), StandardCharsets.UTF_8);
                Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                dirty.set(true);
                plugin.getLogger().warning("used_names.json konnte nicht gespeichert werden: " + ex.getMessage());
            }
        }
    }
}
