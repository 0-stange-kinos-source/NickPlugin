package de.nickplugin;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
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
 * Main class of NickPlugin.
 * Names are changed on packet level only (PacketEvents); the server-side profile
 * of a player is never modified.
 *
 * This plugin needs the PacketEvents plugin to be installed on the server.
 */
public final class NickPlugin extends JavaPlugin {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private UsedNameRegistry usedNames;
    private NickManager nickManager;
    private NickPacketListener packetListener;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        PacketEventsAPI<?> api = PacketEvents.getAPI();
        if (api == null || !api.isInitialized()) {
            getLogger().severe("The PacketEvents plugin is not available or not initialized. Install it from "
                    + "https://modrinth.com/plugin/packetevents - disabling NickPlugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getLogger().info("Hooked into PacketEvents " + api.getVersion()
                + " (server version " + api.getServerManager().getVersion().getReleaseName() + ").");

        usedNames = new UsedNameRegistry(this);
        usedNames.load();
        usedNames.seedFromServer();

        nickManager = new NickManager(this, usedNames, new NameGenerator());
        nickManager.loadStored();

        // Packet listener: replaces the profile in outgoing PlayerInfoUpdate packets
        packetListener = new NickPacketListener(this, nickManager);
        api.getEventManager().registerListener(packetListener);

        getServer().getPluginManager().registerEvents(new ChatListener(nickManager), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(this, nickManager), this);

        NickCommand command = new NickCommand(this, nickManager);
        registerCommand("nick", command);
        registerCommand("unnick", command);

        // Save used_names.json periodically (asynchronously), only if something changed
        getServer().getScheduler().runTaskTimerAsynchronously(this, usedNames::saveIfDirty, 20L * 30L, 20L * 30L);

        // If the plugin was loaded at runtime: register players who are already online
        for (Player online : Bukkit.getOnlinePlayers()) {
            nickManager.handleJoin(online);
        }

        getLogger().info("NickPlugin enabled. Known player names: " + usedNames.size());
    }

    @Override
    public void onDisable() {
        if (packetListener != null && PacketEvents.getAPI() != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
        }
        if (nickManager != null) {
            nickManager.shutdown();
        }
        if (usedNames != null) {
            usedNames.saveIfDirty();
        }
    }

    private <T extends CommandExecutor & TabCompleter> void registerCommand(String name, T handler) {
        PluginCommand pluginCommand = getCommand(name);
        if (pluginCommand == null) {
            getLogger().severe("Command /" + name + " is missing in plugin.yml!");
            return;
        }
        pluginCommand.setExecutor(handler);
        pluginCommand.setTabCompleter(handler);
    }

    // ------------------------------------------------------------------
    // Configuration & messages
    // ------------------------------------------------------------------

    public boolean persistNicks() {
        return getConfig().getBoolean("persist-nicks", true);
    }

    public boolean hideRealSkin() {
        return getConfig().getBoolean("hide-real-skin", true);
    }

    public boolean isDebug() {
        return getConfig().getBoolean("debug", false);
    }

    public long refreshDelayTicks() {
        return Math.max(1L, getConfig().getLong("refresh-delay-ticks", 4L));
    }

    /**
     * Reads a message from config.yml (messages.&lt;key&gt;) and replaces placeholders.
     * Placeholders are passed as key/value pairs, e.g. msg("nick-set-self", "nick", "Foo").
     */
    public Component msg(String key, String... placeholders) {
        String raw = getConfig().getString("messages." + key, "<prefix><red>Missing message: " + key + "</red>");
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
