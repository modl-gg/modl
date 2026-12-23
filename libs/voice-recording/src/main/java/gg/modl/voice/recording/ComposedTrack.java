package gg.modl.voice.recording;

final class ComposedTrack {
    private final SelectedTrack selected;
    private final int channels;
    private final byte[] bytes;
    private final int packets;
    private final long firstPacketMs;
    private final long lastPacketMs;

    ComposedTrack(SelectedTrack selected, int channels, byte[] bytes, int packets, long firstPacketMs, long lastPacketMs) {
        this.selected = selected;
        this.channels = channels;
        this.bytes = bytes;
        this.packets = packets;
        this.firstPacketMs = firstPacketMs;
        this.lastPacketMs = lastPacketMs;
    }

    SelectedTrack selected() {
        return selected;
    }

    int channels() {
        return channels;
    }

    byte[] bytes() {
        return bytes;
    }

    int packets() {
        return packets;
    }

    long firstPacketMs() {
        return firstPacketMs;
    }

    long lastPacketMs() {
        return lastPacketMs;
    }
}
