package de.nickplugin;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Ersetzt das GameProfile (Name ueber dem Kopf + Tab-Liste) in allen ausgehenden
 * PlayerInfoUpdate-Paketen genickter Spieler.
 */
public final class NickPacketListener extends PacketListenerAbstract {

    private final NickManager manager;

    public NickPacketListener(NickManager manager) {
        super(PacketListenerPriority.HIGHEST);
        this.manager = manager;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.PLAYER_INFO_UPDATE) {
            return;
        }

        WrapperPlayServerPlayerInfoUpdate wrapper = new WrapperPlayServerPlayerInfoUpdate(event);
        boolean changed = false;

        for (WrapperPlayServerPlayerInfoUpdate.PlayerInfo entry : wrapper.getEntries()) {
            UserProfile original = entry.getGameProfile();
            if (original == null || original.getUUID() == null) {
                continue;
            }

            String nick = manager.getNick(original.getUUID());
            if (nick == null) {
                continue;
            }

            // Immer das UserProfile mit dem Nickname versehen (entscheidend fuer den Nametag ueber dem Kopf!)
            if (!nick.equals(original.getName())) {
                List<TextureProperty> textures = manager.hideRealSkin()
                        ? new ArrayList<>()
                        : new ArrayList<>(original.getTextureProperties());
                entry.setGameProfile(new UserProfile(original.getUUID(), nick, textures));
                changed = true;
            }

            if (wrapper.getActions().contains(WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_DISPLAY_NAME)) {
                entry.setDisplayName(Component.text(nick));
                changed = true;
            }
        }

        if (changed) {
            event.markForReEncode(true);
        }
    }
}
