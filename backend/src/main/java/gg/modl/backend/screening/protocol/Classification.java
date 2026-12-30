package gg.modl.backend.screening.protocol;

import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiTokenUsage;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record Classification(Map<String, Map<String, Double>> scores, @Nullable AiFailureKind failureKind, AiTokenUsage spent) {
    static Classification failed(AiFailureKind kind, AiTokenUsage spent) {
        return new Classification(Map.of(), kind, spent);
    }

    public Optional<AiFailureKind> failure() {
        return Optional.ofNullable(failureKind);
    }

    public long tokens() {
        return spent.inputTokens() + spent.outputTokens();
    }
}
