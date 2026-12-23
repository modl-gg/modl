package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.screening.settings.ScreeningKind;
import org.jspecify.annotations.Nullable;

public record LiveSignal(
    String playerId,
    String minecraftUuid,
    String username,
    String serverName,
    SignalSource source,
    ScreeningKind screenedBy,
    @Nullable String outcomeTarget,
    @Nullable String category,
    double score,
    int severity,
    WindowLine line
) {
}
