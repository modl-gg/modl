package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.livemoderation.episode.SignalSource;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.screening.settings.ScreeningKind;
import java.util.Set;
import org.jspecify.annotations.Nullable;

record SpokenFlag(
    int lineIndex,
    SignalSource source,
    ScreeningKind screenedBy,
    @Nullable String outcomeTarget,
    @Nullable String category,
    double score,
    int severity
) {
    Set<LiveAlertKind> alertKinds() {
        return LiveAlertKind.of(outcomeTarget, category);
    }
}
