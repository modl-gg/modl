package gg.modl.backend.transcription.probe;

import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiFailureKind;
import java.time.Duration;
import org.jspecify.annotations.Nullable;

public record TranscriptionProbeResult(
    boolean success,
    @Nullable AiFailureKind failure,
    String text,
    Duration latency,
    @Nullable Integer upstreamStatus,
    @Nullable AiResolvedScope resolvedScope
) {
    @Override
    public String toString() {
        return "TranscriptionProbeResult[success=" + success + ", failure=" + failure + ", chars=" + text.length() + "]";
    }
}
