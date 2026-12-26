package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;

import java.util.Collections;
import java.util.List;

final class ComposedTrack {
    private final SelectedTrack selected;
    private final int channels;
    private final int packets;
    private final long firstPacketMs;
    private final long lastPacketMs;
    private final List<TimeSpan> spans;
    private final PacketLosses losses;

    ComposedTrack(SelectedTrack selected, int channels, int packets, long firstPacketMs, long lastPacketMs, List<TimeSpan> spans,
                  PacketLosses losses) {
        this.selected = selected;
        this.channels = channels;
        this.packets = packets;
        this.firstPacketMs = firstPacketMs;
        this.lastPacketMs = lastPacketMs;
        this.spans = Collections.unmodifiableList(spans);
        this.losses = losses;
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

    List<TimeSpan> spans() {
        return spans;
    }

    PacketLosses losses() {
        return losses;
    }

    long speechMs() {
        return Intervals.totalMs(spans);
    }
}
