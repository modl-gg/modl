package dev.simplix.cirrus.bungee.wrapper;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import dev.simplix.cirrus.common.packet.PacketSounds;
import dev.simplix.cirrus.model.SimpleSound;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import net.md_5.bungee.api.connection.ProxiedPlayer;

@RequiredArgsConstructor
public class BungeePlayerWrapper implements CirrusPlayerWrapper {

    private final ProxiedPlayer handle;

    @Override
    public UUID uuid() {
        return handle.getUniqueId();
    }

    @Override
    public ProxiedPlayer handle() {
        return handle;
    }

    @Override
    public void play(SimpleSound sound) {
        PacketSounds.playAtPlayer(PacketEvents.getAPI().getPlayerManager().getUser(handle), sound);
    }

    @Override
    public int protocolVersion() {
        try {
            User user = PacketEvents.getAPI().getPlayerManager().getUser(handle);
            if (user != null) {
                return user.getClientVersion().getProtocolVersion();
            }
        } catch (Throwable ignored) {
        }
        return ClientVersion.getLatest().getProtocolVersion();
    }
}
