package de.nickplugin;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * /nick [name]
 * /nick [spieler] [name]
 * /nick random [spieler]
 * /nick reset [spieler]
 * /nick list
 * /unnick [spieler]
 */
public final class NickCommand implements CommandExecutor, TabCompleter {

    private final NickPlugin plugin;
    private final NickManager manager;

    public NickCommand(NickPlugin plugin, NickManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {

        if (command.getName().equalsIgnoreCase("unnick")) {
            if (args.length > 1) {
                plugin.send(sender, "usage-unnick");
                return true;
            }
            handleReset(sender, args.length == 1 ? args[0] : null);
            return true;
        }

        if (!hasAnyNickPermission(sender)) {
            plugin.send(sender, "no-permission");
            return true;
        }
        if (args.length == 0) {
            plugin.send(sender, "usage");
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "random" -> {
                if (args.length > 2) {
                    plugin.send(sender, "usage");
                } else {
                    handleRandom(sender, args.length == 2 ? args[1] : null);
                }
            }
            case "reset" -> {
                if (args.length > 2) {
                    plugin.send(sender, "usage");
                } else {
                    handleReset(sender, args.length == 2 ? args[1] : null);
                }
            }
            case "list" -> handleList(sender);
            default -> {
                if (args.length == 1) {
                    handleSet(sender, null, args[0]);
                } else if (args.length == 2) {
                    handleSet(sender, args[0], args[1]);
                } else {
                    plugin.send(sender, "usage");
                }
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Unterbefehle
    // ------------------------------------------------------------------

    private void handleSet(CommandSender sender, String targetName, String nickName) {
        Player target = resolveTarget(sender, targetName, "nick.use");
        if (target == null) {
            return;
        }

        boolean bypass = sender.hasPermission("nick.bypass.blacklist");
        NickManager.Outcome outcome = manager.setNick(target, nickName, bypass);

        switch (outcome.status()) {
            case SUCCESS -> notifyNickSet(sender, target, outcome.nick());
            case INVALID_FORMAT -> plugin.send(sender, "invalid-name", "name", nickName);
            case OWN_REAL_NAME -> plugin.send(sender, "own-name");
            case NAME_IN_USE_BY_NICK -> plugin.send(sender, "name-in-use", "name", nickName);
            case BLACKLISTED -> plugin.send(sender, "name-blacklisted", "name", nickName);
        }
    }

    private void handleRandom(CommandSender sender, String targetName) {
        if (!sender.hasPermission("nick.random")) {
            plugin.send(sender, "no-permission");
            return;
        }
        Player target = resolveTarget(sender, targetName, "nick.random");
        if (target == null) {
            return;
        }
        String nick = manager.setRandom(target);
        notifyNickSet(sender, target, nick);
    }

    private void handleReset(CommandSender sender, String targetName) {
        // Spieler ist offline: gespeicherten Nick entfernen (nur mit nick.other)
        if (targetName != null && Bukkit.getPlayerExact(targetName) == null) {
            if (!sender.hasPermission("nick.other")) {
                plugin.send(sender, "no-permission");
                return;
            }
            String removed = manager.resetOffline(targetName);
            if (removed == null) {
                plugin.send(sender, "player-not-found", "player", targetName);
            } else {
                plugin.send(sender, "reset-offline", "player", targetName);
            }
            return;
        }

        Player target = resolveTarget(sender, targetName, "nick.use");
        if (target == null) {
            return;
        }
        if (!manager.reset(target)) {
            plugin.send(sender, "not-nicked", "player", target.getName());
            return;
        }
        if (isSelf(sender, target)) {
            plugin.send(sender, "reset-self");
        } else {
            plugin.send(sender, "reset-other", "player", target.getName());
            plugin.send(target, "reset-target");
        }
    }

    private void handleList(CommandSender sender) {
        if (!sender.hasPermission("nick.list")) {
            plugin.send(sender, "no-permission");
            return;
        }
        List<NickManager.Entry> entries = manager.listEntries();
        if (entries.isEmpty()) {
            plugin.send(sender, "list-empty");
            return;
        }
        plugin.send(sender, "list-header", "count", String.valueOf(entries.size()));
        for (NickManager.Entry entry : entries) {
            plugin.send(sender, "list-entry",
                    "player", entry.realName(),
                    "nick", entry.nick(),
                    "state", entry.online() ? "online" : "offline");
        }
    }

    // ------------------------------------------------------------------
    // Hilfsmethoden
    // ------------------------------------------------------------------

    private void notifyNickSet(CommandSender sender, Player target, String nick) {
        if (isSelf(sender, target)) {
            plugin.send(sender, "nick-set-self", "nick", nick);
        } else {
            plugin.send(sender, "nick-set-other", "player", target.getName(), "nick", nick);
            plugin.send(target, "nick-set-target", "nick", nick);
        }
    }

    private boolean isSelf(CommandSender sender, Player target) {
        return sender instanceof Player senderPlayer && senderPlayer.getUniqueId().equals(target.getUniqueId());
    }

    /**
     * Ermittelt den Zielspieler und prueft die Berechtigung:
     * eigener Spieler -> selfPermission, fremder Spieler -> nick.other.
     */
    private Player resolveTarget(CommandSender sender, String targetName, String selfPermission) {
        if (targetName == null) {
            if (!(sender instanceof Player self)) {
                plugin.send(sender, "console-needs-player");
                return null;
            }
            if (!sender.hasPermission(selfPermission)) {
                plugin.send(sender, "no-permission");
                return null;
            }
            return self;
        }

        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            plugin.send(sender, "player-not-found", "player", targetName);
            return null;
        }

        if (isSelf(sender, target)) {
            if (!sender.hasPermission(selfPermission)) {
                plugin.send(sender, "no-permission");
                return null;
            }
        } else if (!sender.hasPermission("nick.other")) {
            plugin.send(sender, "no-permission");
            return null;
        }
        return target;
    }

    private boolean hasAnyNickPermission(CommandSender sender) {
        return sender.hasPermission("nick.use")
                || sender.hasPermission("nick.other")
                || sender.hasPermission("nick.random")
                || sender.hasPermission("nick.list");
    }

    // ------------------------------------------------------------------
    // Tab-Completion
    // ------------------------------------------------------------------

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> options = new ArrayList<>();

        if (command.getName().equalsIgnoreCase("unnick")) {
            if (args.length == 1 && sender.hasPermission("nick.other")) {
                options.addAll(onlineNames());
            }
            return filter(options, args.length == 0 ? "" : args[args.length - 1]);
        }

        if (args.length == 1) {
            if (sender.hasPermission("nick.random")) {
                options.add("random");
            }
            if (sender.hasPermission("nick.use") || sender.hasPermission("nick.other")) {
                options.add("reset");
            }
            if (sender.hasPermission("nick.list")) {
                options.add("list");
            }
            if (sender.hasPermission("nick.other")) {
                options.addAll(onlineNames());
            }
            return filter(options, args[0]);
        }

        if (args.length == 2) {
            String first = args[0].toLowerCase(Locale.ROOT);
            if ((first.equals("random") || first.equals("reset")) && sender.hasPermission("nick.other")) {
                options.addAll(onlineNames());
            }
            return filter(options, args[1]);
        }

        return Collections.emptyList();
    }

    private List<String> onlineNames() {
        List<String> names = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            names.add(player.getName());
        }
        return names;
    }

    private List<String> filter(List<String> options, String typed) {
        String prefix = typed.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                result.add(option);
            }
        }
        Collections.sort(result, String.CASE_INSENSITIVE_ORDER);
        return result;
    }
}
