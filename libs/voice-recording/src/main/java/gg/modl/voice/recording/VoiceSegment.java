package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class VoiceSegment {
    private final UUID speaker;
    private final long startedAtMs;
    private final int durationMs;
    private final int channels;
    private final byte[] oggOpus;
    private final List<TimeSpan> spans;

    VoiceSegment(UUID speaker, long startedAtMs, int durationMs, int channels, byte[] oggOpus, List<TimeSpan> spans) {
        this.speaker = speaker;
        this.startedAtMs = startedAtMs;
        this.durationMs = durationMs;
        this.channels = channels;
        this.oggOpus = oggOpus;
        this.spans = Collections.unmodifiableList(spans);
    }

    public UUID speaker() {
        return speaker;
    }

    public long startedAtMs() {
        return startedAtMs;
    }

    public int durationMs() {
        return durationMs;
    }

    public int channels() {
        return channels;
    }

    public List<TimeSpan> spans() {
        return spans;
    }

    public int oggOpusBytes() {
        return oggOpus.length;
    }

    public ByteBuffer oggOpus() {
        return ByteBuffer.wrap(oggOpus).asReadOnlyBuffer();
    }

    public void writeOggOpus(OutputStream out) throws IOException {
        out.write(oggOpus);
    }
}
