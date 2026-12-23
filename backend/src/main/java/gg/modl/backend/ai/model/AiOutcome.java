package gg.modl.backend.ai.model;

import org.jspecify.annotations.Nullable;

public sealed interface AiOutcome {
    AiRequestShape shape();

    record Completed(String text, AiRequestShape shape, @Nullable AiTokenUsage usage) implements AiOutcome {
    }

    record Failed(AiCallFailure failure, AiRequestShape shape) implements AiOutcome {
    }
}
