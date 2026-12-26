package gg.modl.backend.transcription.audio;

import gg.modl.voice.format.OffsetTable;

public final class SpeechRequest {
    private final byte[] oggOpus;
    private final OffsetTable offsets;

    public SpeechRequest(byte[] oggOpus, OffsetTable offsets) {
        this.oggOpus = oggOpus.clone();
        this.offsets = offsets;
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

    public long durationMs() {
        return offsets.requestDurationMs();
    }
}
