package gg.modl.backend.transcription.audio;

import gg.modl.voice.format.OffsetTable;
import gg.modl.voice.format.TimeSpan;
import java.util.List;

public final class SpeechRequest {
    private final byte[] oggOpus;
    private final OffsetTable offsets;
    private final List<TimeSpan> spans;

    public SpeechRequest(byte[] oggOpus, OffsetTable offsets, List<TimeSpan> spans) {
        this.oggOpus = oggOpus.clone();
        this.offsets = offsets;
        this.spans = List.copyOf(spans);
    }

    public byte[] oggOpus() {
        return oggOpus.clone();
    }

    public int sizeBytes() {
        return oggOpus.length;
    }

    public OffsetTable offsets() {
        return offsets;
    }

    public List<TimeSpan> spans() {
        return spans;
    }

    public long durationMs() {
        return offsets.requestDurationMs();
    }
}
