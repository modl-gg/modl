package gg.modl.backend.ai.decision;

import gg.modl.backend.punishment.service.JudgementOutcome;

public enum AiDecision {
    APPLIED(true),
    CONFIRMED(true),
    DISMISSED(false),
    PARDONED(false),
    ROLLED_BACK(false);

    private final boolean agrees;

    AiDecision(boolean agrees) {
        this.agrees = agrees;
    }

    public boolean agrees() {
        return agrees;
    }

    static AiDecision of(JudgementOutcome outcome) {
        return switch (outcome) {
            case CONFIRMED -> CONFIRMED;
            case PARDONED -> PARDONED;
            case ROLLED_BACK -> ROLLED_BACK;
        };
    }
}
