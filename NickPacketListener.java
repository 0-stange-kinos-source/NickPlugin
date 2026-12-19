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

/**
 * Faengt jedes ausgehende PlayerInfoUpdate ab und ersetzt das UserProfile genickter Spieler
 * VOR dem Versand durch ein Profil mit dem Nickname. Da der Client Nametag und Tab-Liste aus
 * diesem Profil bezieht (auch Lunar Client, Badlion & Co.), ist das fuer alle Clients identisch.
 */
public final class NickPacketListener extends PacketListenerAbstract {

    private final NickManager manager;

    public NickPacketListener(NickManager manager) {
        super(PacketListenerPriority.HIGH);
        this.manager = manager;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.PLAYER_INFO_UPDATE) {
            return;
        }

        WrapperPlayServerPlayerInfoUpdate wrapper = new WrapperPlayServerPlayerInfoUpdate(event);

        // Der Name steckt nur in ADD_PLAYER; andere Aktionen (Ping, Gamemode, ...) bleiben unberuehrt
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
        }

        if (changed) {
            event.markForReEncode(true);
        }
    }
}
