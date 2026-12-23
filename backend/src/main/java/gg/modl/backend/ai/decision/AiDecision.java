package gg.modl.backend.ai.decision;

public enum AiDecision {
    APPLIED(true),
    CONFIRMED(true),
    DISMISSED(false),
    PARDONED(false);

    private final boolean agrees;

    AiDecision(boolean agrees) {
        this.agrees = agrees;
    }

    public boolean agrees() {
        return agrees;
    }
}
