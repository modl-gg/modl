package gg.modl.minecraft.modded.adapter.menu;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import dev.simplix.cirrus.common.packet.PacketSounds;
import dev.simplix.cirrus.model.SimpleSound;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

final class ModdedPlayerWrapper implements CirrusPlayerWrapper {
    private final ServerPlayer player;

    ModdedPlayerWrapper(ServerPlayer player) {
        this.player = player;
    }

    @Override
    public UUID uuid() {
        return player.getUUID();
    }

    @Override
    public Object handle() {
        return player;
    }

    @Override
    public int protocolVersion() {
        User user = PacketEvents.getAPI().getPlayerManager().getUser(player);
        return user == null ? ClientVersion.getLatest().getProtocolVersion() : user.getClientVersion().getProtocolVersion();
    }

    @Override
    public void play(SimpleSound sound) {
        PacketSounds.playAtPlayer(PacketEvents.getAPI().getPlayerManager().getUser(player), sound);
    }
}
