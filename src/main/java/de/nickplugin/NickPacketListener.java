package de.nickplugin;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Intercepts every outgoing PlayerInfoUpdate packet and replaces the UserProfile of nicked players
 * BEFORE it is sent, with a profile that carries the nickname. The client derives the name tag and
 * the tab list entry from this profile (also Lunar Client, Badlion, ...), so it works the same everywhere.
 */
public final class NickPacketListener extends PacketListenerAbstract {

    private final NickPlugin plugin;
    private final NickManager manager;
    private final AtomicBoolean firstPacketSeen = new AtomicBoolean(false);

    public NickPacketListener(NickPlugin plugin, NickManager manager) {
        super(PacketListenerPriority.HIGH);
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.PLAYER_INFO_UPDATE) {
            return;
        }

        if (firstPacketSeen.compareAndSet(false, true)) {
            plugin.getLogger().info("Packet interception works: the first PlayerInfoUpdate packet was seen.");
        }

        WrapperPlayServerPlayerInfoUpdate wrapper = new WrapperPlayServerPlayerInfoUpdate(event);

        // The name is only part of ADD_PLAYER; other actions (latency, game mode, ...) stay untouched
        if (!wrapper.getActions().contains(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER)) {
            return;
        }

        boolean changed = false;
        for (WrapperPlayServerPlayerInfoUpdate.PlayerInfo entry : wrapper.getEntries()) {
            UserProfile original = entry.getGameProfile();
            if (original == null || original.getUUID() == null) {
                continue;
            }
            String nick = manager.getNick(original.getUUID());
            if (nick == null || nick.equals(original.getName())) {
                continue;
            }

            List<TextureProperty> textures = manager.hideRealSkin()
                    ? new ArrayList<>()
                    : new ArrayList<>(original.getTextureProperties());

            entry.setGameProfile(new UserProfile(original.getUUID(), nick, textures));
            changed = true;

            if (plugin.isDebug()) {
                plugin.getLogger().info("[debug] Rewrote profile " + original.getName() + " -> " + nick
                        + " for " + event.getUser().getName());
            }
        }

        if (changed) {
            event.markForReEncode(true);
        }
    }
}
