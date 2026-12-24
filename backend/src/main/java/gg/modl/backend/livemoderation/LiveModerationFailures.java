package gg.modl.backend.livemoderation;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import java.util.List;

public final class LiveModerationFailures {
    public static final String LIVE_RULE_INVALID = "LIVE_RULE_INVALID";
    public static final String LIVE_VOICE_OFF = "LIVE_VOICE_OFF";
    public static final String LIVE_VOICE_NOT_LOCAL = "LIVE_VOICE_NOT_LOCAL";
    public static final String LIVE_OUTCOME_NOT_READY = "LIVE_OUTCOME_NOT_READY";
    public static final String LIVE_LIMITS_INVALID = "LIVE_LIMITS_INVALID";
    public static final String LIVE_WATCH_LIMIT = "LIVE_WATCH_LIMIT";
    public static final String LIVE_WATCH_FULL = "LIVE_WATCH_FULL";

    private LiveModerationFailures() {
    }

    public static ValidationException ruleInvalid(FieldProblem problem) {
        return new FieldValidationException("Live moderation rule " + problem.field() + " is invalid: " + problem.message(),
            LIVE_RULE_INVALID, List.of(problem));
    }

    public static ConflictException outcomeNotReady(String outcomeTarget) {
        return new ConflictException("Outcome " + outcomeTarget + " has not reached the agreement needed to act", LIVE_OUTCOME_NOT_READY);
    }

    public static ValidationException limitsInvalid(String problem) {
        return new ValidationException(problem, LIVE_LIMITS_INVALID);
    }

    public static ValidationException voiceNotLocal() {
        return new ValidationException("Live voice moderation of everyone needs a transcription provider on a local or private address",
            LIVE_VOICE_NOT_LOCAL);
    }

    public static ConflictException watchLimit() {
        return new ConflictException("You reached the daily limit of watched players", LIVE_WATCH_LIMIT);
    }

    public static ConflictException watchFull() {
        return new ConflictException("The watch list is full", LIVE_WATCH_FULL);
    }

    public static ConflictException voiceOff() {
        return new ConflictException("Live voice moderation is off", LIVE_VOICE_OFF);
    }
}
