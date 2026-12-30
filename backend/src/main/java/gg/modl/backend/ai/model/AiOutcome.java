package gg.modl.backend.ai.model;

import org.jspecify.annotations.Nullable;

public sealed interface AiOutcome {
    int CHARACTERS_PER_TOKEN = 4;

    AiRequestShape shape();

    AiTokenUsage spent(long estimatedInputTokens, int maxOutputTokens);

    record Completed(String text, AiRequestShape shape, @Nullable AiTokenUsage usage) implements AiOutcome {
        @Override
        public AiTokenUsage spent(long estimatedInputTokens, int maxOutputTokens) {
            return usage != null ? usage : new AiTokenUsage(estimatedInputTokens, text.length() / CHARACTERS_PER_TOKEN);
        }
    }

    record Failed(AiCallFailure failure, AiRequestShape shape) implements AiOutcome {
        @Override
        public AiTokenUsage spent(long estimatedInputTokens, int maxOutputTokens) {
            if (!failure.kind().answered()) {
                return new AiTokenUsage(0, 0);
            }
            return new AiTokenUsage(estimatedInputTokens, failure.kind() == AiFailureKind.TRUNCATED ? maxOutputTokens : 0);
        }
    }
}
