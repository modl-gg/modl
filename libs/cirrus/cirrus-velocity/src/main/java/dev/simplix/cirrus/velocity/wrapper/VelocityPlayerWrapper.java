package dev.simplix.cirrus.velocity.wrapper;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.velocitypowered.api.proxy.Player;
import dev.simplix.cirrus.common.packet.PacketSounds;
import dev.simplix.cirrus.model.SimpleSound;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class VelocityPlayerWrapper implements CirrusPlayerWrapper {

    private final Player player;

    @Override
    public UUID uuid() {
        return player.getUniqueId();
    }

    @Override
    public Player handle() {
        return player;
    }

    @Override
    public int protocolVersion() {
        try {
            User user = PacketEvents.getAPI().getPlayerManager().getUser(player);

            return user.getClientVersion().getProtocolVersion();
        } catch (Throwable ignored) {
        }
        return ClientVersion.getLatest().getProtocolVersion();
    }

    @Override
    public void play(SimpleSound sound) {
        PacketSounds.playAtPlayer(PacketEvents.getAPI().getPlayerManager().getUser(player), sound);
    }
}
