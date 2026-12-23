package gg.modl.backend.transcription;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ServiceUnavailableException;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import java.time.Duration;

public final class TranscriptionFailures {
    public static final String TRANSCRIPTION_NOT_CONFIGURED = "TRANSCRIPTION_NOT_CONFIGURED";
    public static final String TRANSCRIPTION_BUDGET_EXHAUSTED = "TRANSCRIPTION_BUDGET_EXHAUSTED";
    public static final String TRANSCRIPTION_UNAVAILABLE = "TRANSCRIPTION_UNAVAILABLE";

    private TranscriptionFailures() {
    }

    public static ConflictException notConfigured() {
        return new ConflictException("No transcription provider is configured", TRANSCRIPTION_NOT_CONFIGURED);
    }

    public static TooManyRequestsException budgetExhausted(Duration retryAfter) {
        return new TooManyRequestsException("The transcription budget is used up", TRANSCRIPTION_BUDGET_EXHAUSTED, retryAfter);
    }

    public static ServiceUnavailableException unavailable(Duration retryAfter) {
        return new ServiceUnavailableException("The transcription provider is not available right now", TRANSCRIPTION_UNAVAILABLE, retryAfter);
    }
}
