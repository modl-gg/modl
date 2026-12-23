package gg.modl.backend.transcription.audio;

import java.util.List;

public record OggOpusStream(int channels, int preSkip, List<byte[]> packets, long durationMs) {
    public OggOpusStream {
        packets = List.copyOf(packets);
    }

    @Override
    public String toString() {
        return "OggOpusStream[channels=" + channels + ", packets=" + packets.size() + ", durationMs=" + durationMs + "]";
    }
}
