package de.nickplugin;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.Locale;

/**
 * Zeigt im Chat den Nickname statt des echten Namens.
 * Ein bereits gesetzter Renderer (z. B. von einem Chat-Format-Plugin) bleibt erhalten,
 * es wird nur der Anzeigename ausgetauscht, falls dort noch der echte Name steht.
 */
public final class ChatListener implements Listener {

    private final NickManager manager;

    public ChatListener(NickManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        String nick = manager.getNick(player.getUniqueId());
        if (nick == null) {
            return;
        }

        Component nickComponent = Component.text(nick);
        String realName = player.getName().toLowerCase(Locale.ROOT);
        ChatRenderer original = event.renderer();

        event.renderer((source, sourceDisplayName, message, viewer) -> {
            String plain = PlainTextComponentSerializer.plainText().serialize(sourceDisplayName).toLowerCase(Locale.ROOT);
            Component shownName = plain.contains(realName) ? nickComponent : sourceDisplayName;
            return original.render(source, shownName, message, viewer);
        });
    }
}
