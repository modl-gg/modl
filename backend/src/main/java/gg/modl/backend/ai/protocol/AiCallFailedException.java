package gg.modl.backend.ai.protocol;

import gg.modl.backend.ai.model.AiCallFailure;
import gg.modl.backend.ai.model.AiFailureKind;

public final class AiCallFailedException extends Exception {
    private final transient AiCallFailure failure;

    public AiCallFailedException(AiCallFailure failure) {
        super(failure.kind().name(), null, false, false);
        this.failure = failure;
    }

    public AiCallFailedException(AiFailureKind kind) {
        this(AiCallFailure.of(kind));
    }

    public AiCallFailure failure() {
        return failure;
    }
}
