package gg.modl.backend.update.rollout;

enum RolloutEnd {
    PANEL_RUNS_IT("this modl server runs it"),
    NOT_NEWER("it is not newer than this modl server"),
    NOT_POSSIBLE_HERE("this installation cannot update together with its servers"),
    UPDATE_FAILED("the update failed and was rolled back"),
    RELEASE_REJECTED("its release file no longer verifies");

    private final String reason;

    RolloutEnd(String reason) {
        this.reason = reason;
    }

    String reason() {
        return reason;
    }
}
