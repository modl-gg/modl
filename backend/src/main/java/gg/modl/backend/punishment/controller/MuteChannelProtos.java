package gg.modl.backend.punishment.controller;

import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.proto.modl.v1.MuteChannel;
import java.util.ArrayList;
import java.util.List;

public final class MuteChannelProtos {
    private MuteChannelProtos() {
    }

    public static List<MuteChannel> of(MuteChannels channels) {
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
