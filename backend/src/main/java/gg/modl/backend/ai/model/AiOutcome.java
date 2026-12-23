package gg.modl.backend.ai.model;

import org.jspecify.annotations.Nullable;

public sealed interface AiOutcome {
    AiRequestShape shape();

    record Completed(String text, AiRequestShape shape, @Nullable AiTokenUsage usage) implements AiOutcome {
        public Completed(String text, AiRequestShape shape) {
            this(text, shape, null);
        }
    }

    record Failed(AiCallFailure failure, AiRequestShape shape) implements AiOutcome {
    }
}
