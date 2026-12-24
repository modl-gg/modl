package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.screening.settings.ScreeningKind;
import java.util.Locale;
import java.util.Set;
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
    public Set<LiveAlertKind> alertKinds() {
        return LiveAlertKind.of(outcomeTarget, category);
    }

    public String target() {
        if (outcomeTarget != null) {
            return outcomeTarget;
        }
        return category != null ? category : source.name().toLowerCase(Locale.ROOT);
    }
}
