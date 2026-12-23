package gg.modl.backend.livemoderation;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;

public final class LiveModerationFailures {
    public static final String LIVE_RULE_INVALID = "LIVE_RULE_INVALID";
    public static final String LIVE_VOICE_OFF = "LIVE_VOICE_OFF";

    private LiveModerationFailures() {
    }

    public static ValidationException ruleInvalid(String rule, String problem) {
        return new ValidationException("Live moderation rule " + rule + " is invalid: " + problem, LIVE_RULE_INVALID);
    }

    public static ConflictException voiceOff() {
        return new ConflictException("Live voice moderation is off", LIVE_VOICE_OFF);
    }
}
