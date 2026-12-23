package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.voice.format.TimeSpan;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class VoiceSegment implements AutoCloseable {
    private final UUID speaker;
    private final long startedAtMs;
    private final int durationMs;
    private final int channels;
    private final int oggOpusBytes;
    private final List<TimeSpan> spans;
    private final EvidenceShare share;
    private byte @Nullable [] oggOpus;

    VoiceSegment(UUID speaker, long startedAtMs, int durationMs, int channels, byte[] oggOpus, List<TimeSpan> spans, EvidenceShare share) {
        this.speaker = speaker;
        this.startedAtMs = startedAtMs;
        this.durationMs = durationMs;
        this.channels = channels;
        this.oggOpus = oggOpus;
        this.oggOpusBytes = oggOpus.length;
        this.spans = Collections.unmodifiableList(spans);
        this.share = share;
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
        return oggOpusBytes;
    }

    public synchronized ByteBuffer oggOpus() {
        return ByteBuffer.wrap(open()).asReadOnlyBuffer();
    }

    public synchronized void writeOggOpus(OutputStream out) throws IOException {
        out.write(open());
    }

    @Override
    public synchronized void close() {
        if (oggOpus == null) return;
        oggOpus = null;
        share.releaseReservation(oggOpusBytes);
    }

    private byte[] open() {
        byte[] bytes = oggOpus;
        if (bytes == null) throw new IllegalStateException("The voice segment was closed");
        return bytes;
    }
}
