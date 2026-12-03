package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import java.util.ArrayList;
import java.util.List;

final class RecordingPlayerManager implements PlayerManager {

    private final List<PacketWrapper<?>> sent = new ArrayList<>();

    List<PacketWrapper<?>> sent() {
        return sent;
    }

    @Override
    public int getPing(Object player) {
        return 0;
    }

    @Override
    public ClientVersion getClientVersion(Object player) {
        return ClientVersion.getLatest();
    }

    @Override
    public Object getChannel(Object player) {
        return player;
    }

    @Override
    public User getUser(Object player) {
        return null;
    }

    @Override
    public void sendPacket(Object player, PacketWrapper<?> wrapper) {
        sent.add(wrapper);
    }
}
