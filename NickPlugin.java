package de.nickplugin;

import com.github.retrooper.packetevents.PacketEvents;
import io.github.retrooper.packetevents.factory.spigot.SpigotPacketEventsBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

/**
 * Hauptklasse des NickPlugins.
 * Die echte Namensaenderung passiert ausschliesslich auf Paketebene (PacketEvents),
 * das Server-Profil der Spieler wird nie veraendert.
 */
public final class NickPlugin extends JavaPlugin {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private UsedNameRegistry usedNames;
    private NickManager nickManager;

    @Override
    public void onLoad() {
        PacketEvents.setAPI(SpigotPacketEventsBuilder.build(this));
        PacketEvents.getAPI().getSettings()
                .reEncodeByDefault(false)
                .checkForUpdates(false)
                .bStats(false);
        PacketEvents.getAPI().load();
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        PacketEvents.getAPI().init();

        usedNames = new UsedNameRegistry(this);
        usedNames.load();
        usedNames.seedFromServer();

        nickManager = new NickManager(this, usedNames, new NameGenerator());
        nickManager.loadStored();

        // Paket-Listener: ersetzt das GameProfile im ausgehenden PlayerInfoUpdate
        PacketEvents.getAPI().getEventManager().registerListener(new NickPacketListener(nickManager));

        getServer().getPluginManager().registerEvents(new ChatListener(nickManager), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(this, nickManager), this);

        NickCommand command = new NickCommand(this, nickManager);
        registerCommand("nick", command);
        registerCommand("unnick", command);

        // used_names.json regelmaessig (asynchron) sichern, wenn sich etwas geaendert hat
        getServer().getScheduler().runTaskTimerAsynchronously(this, usedNames::saveIfDirty, 20L * 30L, 20L * 30L);

        // Falls das Plugin zur Laufzeit geladen wurde: bereits anwesende Spieler erfassen
        for (Player online : Bukkit.getOnlinePlayers()) {
            nickManager.handleJoin(online);
        }

        getLogger().info("NickPlugin aktiviert. Bekannte Spielernamen: " + usedNames.size());
    }

    @Override
    public void onDisable() {
        if (nickManager != null) {
            nickManager.shutdown();
        }
        if (usedNames != null) {
            usedNames.saveIfDirty();
        }
        if (PacketEvents.getAPI() != null) {
            PacketEvents.getAPI().terminate();
        }
    }

    private <T extends CommandExecutor & TabCompleter> void registerCommand(String name, T handler) {
        PluginCommand pluginCommand = getCommand(name);
        if (pluginCommand == null) {
            getLogger().severe("Befehl /" + name + " fehlt in der plugin.yml!");
            return;
        }
        pluginCommand.setExecutor(handler);
        pluginCommand.setTabCompleter(handler);
    }

    // ------------------------------------------------------------------
    // Konfiguration & Nachrichten
    // ------------------------------------------------------------------

    public boolean persistNicks() {
        return getConfig().getBoolean("persist-nicks", true);
    }

    public boolean hideRealSkin() {
        return getConfig().getBoolean("hide-real-skin", true);
    }

    public long refreshDelayTicks() {
        return Math.max(1L, getConfig().getLong("refresh-delay-ticks", 2L));
    }

    /**
     * Liest eine Nachricht aus der config.yml (messages.&lt;key&gt;) und ersetzt Platzhalter.
     * Platzhalter werden als Schluessel/Wert-Paare uebergeben, z. B. msg("nick-set-self", "nick", "Foo").
     */
    public Component msg(String key, String... placeholders) {
        String raw = getConfig().getString("messages." + key, "<prefix><red>Fehlende Nachricht: " + key + "</red>");
        String prefix = getConfig().getString("messages.prefix", "");

        List<TagResolver> resolvers = new ArrayList<>();
        resolvers.add(Placeholder.parsed("prefix", prefix));
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            resolvers.add(Placeholder.unparsed(placeholders[i], placeholders[i + 1]));
        }
        return MINI.deserialize(raw, TagResolver.resolver(resolvers));
    }

    public void send(CommandSender receiver, String key, String... placeholders) {
        receiver.sendMessage(msg(key, placeholders));
    }
}
