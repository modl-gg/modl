package gg.modl.backend.livemoderation.budget;

public enum LadderState {
    NORMAL,
    SEVERE_ONLY,
    REPORTS_ONLY,
    PAUSED;

    static final double SEVERE_ONLY_SHARE = 0.7;
    static final double REPORTS_ONLY_SHARE = 0.9;
    static final double PAUSED_SHARE = 1.0;
    public static final int SEVERE = 3;

    static LadderState of(double share) {
        if (share >= PAUSED_SHARE) {
            return PAUSED;
        }
        if (share >= REPORTS_ONLY_SHARE) {
            return REPORTS_ONLY;
        }
        return share >= SEVERE_ONLY_SHARE ? SEVERE_ONLY : NORMAL;
    }

    public boolean escalates(int severity) {
        return switch (this) {
            case NORMAL -> true;
            case SEVERE_ONLY -> severity >= SEVERE;
            case REPORTS_ONLY, PAUSED -> false;
        };
    }

    public boolean tickets() {
        return this != PAUSED;
    }
}
