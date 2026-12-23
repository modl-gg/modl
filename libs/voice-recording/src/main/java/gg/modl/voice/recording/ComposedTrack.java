package gg.modl.voice.recording;

final class ComposedTrack {
    private final SelectedTrack selected;
    private final int channels;
    private final int packets;
    private final long firstPacketMs;
    private final long lastPacketMs;

    ComposedTrack(SelectedTrack selected, int channels, int packets, long firstPacketMs, long lastPacketMs) {
        this.selected = selected;
        this.channels = channels;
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
