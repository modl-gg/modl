package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.episode.SignalSource;
import gg.modl.backend.screening.settings.ScreeningKind;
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
    String target() {
        return LiveSignal.targetOf(outcomeTarget, category, source);
    }
}
