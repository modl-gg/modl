package gg.modl.backend.ai.model;

public record AiTokenUsage(long inputTokens, long outputTokens) {
    public AiTokenUsage {
        if (inputTokens < 0 || outputTokens < 0) {
            throw new IllegalArgumentException("Token counts are never negative");
        }
    }
}
