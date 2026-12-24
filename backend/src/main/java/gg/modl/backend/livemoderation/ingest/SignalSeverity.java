package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.livemoderation.budget.LadderState;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.screening.settings.ScreeningKind;

public final class SignalSeverity {
    public static final int FLAG = 1;
    static final int SCREENED = 2;

    private SignalSeverity() {
    }

    public static int ofScreening(LiveModerationSettings settings, ScreeningKind kind, double score) {
        return settings.outcomes().ticketsWithoutEscalation(kind, score) ? LadderState.SEVERE : SCREENED;
    }
}
