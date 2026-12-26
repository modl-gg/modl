package gg.modl.backend.livemoderation.budget;

import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

@Component
public class DegradationLadder {
    static final String POOL = "live escalation";

    private final LiveUsage usage;
    private final LiveModerationNotices notices;
    private final AtomicReference<LadderState> state = new AtomicReference<>(LadderState.NORMAL);

    public DegradationLadder(LiveUsage usage, LiveModerationNotices notices) {
        this.usage = usage;
        this.notices = notices;
    }

    public LadderState current(LiveUsageLimits limits) {
        LiveUsage.BudgetShare share = usage.share(limits);
        LadderState next = LadderState.of(share.fraction());
        LadderState previous = state.getAndSet(next);
        if (next != previous) {
            announce(next, share);
        }
        return next;
    }

    public LadderState stateFor(LiveUsageLimits limits) {
        return LadderState.of(usage.share(limits).fraction());
    }

    private void announce(LadderState next, LiveUsage.BudgetShare share) {
        switch (next) {
            case REPORTS_ONLY -> notices.limited(POOL, share.resetsAt());
            case PAUSED -> notices.paused(share.resetsAt());
            case NORMAL, SEVERE_ONLY -> {
            }
        }
    }
}
