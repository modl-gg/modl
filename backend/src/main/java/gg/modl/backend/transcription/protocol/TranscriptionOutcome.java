package gg.modl.backend.transcription.protocol;

import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiCallFailure;
import org.jspecify.annotations.Nullable;

public sealed interface TranscriptionOutcome {
    @Nullable
    AiResolvedScope resolvedScope();

    record Transcribed(TranscriptSegments transcript, @Nullable AiResolvedScope resolvedScope) implements TranscriptionOutcome {
    }

    record Failed(AiCallFailure failure, @Nullable AiResolvedScope resolvedScope) implements TranscriptionOutcome {
    }
}
