package gg.modl.backend.player.controller;

import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.proto.modl.v1.MuteChannel;
import java.util.ArrayList;
import java.util.List;

final class MuteChannelProtos {
    private MuteChannelProtos() {
    }

    static List<MuteChannel> of(MuteChannels channels) {
        List<MuteChannel> wire = new ArrayList<>(2);
        if (channels.chat()) {
            wire.add(MuteChannel.MUTE_CHANNEL_CHAT);
        }
        if (channels.voice()) {
            wire.add(MuteChannel.MUTE_CHANNEL_VOICE);
        }
        return wire;
    }
}
