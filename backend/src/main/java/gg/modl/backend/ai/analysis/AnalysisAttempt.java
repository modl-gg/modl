package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.model.AiFailureKind;

public enum AnalysisAttempt {
    SETTLED,
    DEFERRED,
    FAILED;

    public static AnalysisAttempt after(AiFailureKind failure) {
        return switch (failure) {
            case INVALID_RESPONSE, TRUNCATED, REFUSED, FILTERED, REPORTER_LIMIT -> SETTLED;
            case BUSY, HOURLY_BUDGET, DAILY_BUDGET -> DEFERRED;
            case AUTH, PERMISSION, QUOTA, RATE_LIMITED, MODEL_NOT_FOUND, INVALID_REQUEST, CONNECT, TLS, TIMEOUT, BLOCKED_ADDRESS,
                 REDIRECT, RESPONSE_TOO_LARGE, PROVIDER_ERROR, LIST_UNSUPPORTED -> FAILED;
        };
    }
}
