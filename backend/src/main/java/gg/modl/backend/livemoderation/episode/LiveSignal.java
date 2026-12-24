package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.screening.settings.ScreeningKind;
import org.jspecify.annotations.Nullable;
import java.util.Locale;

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
    public String target() {
        return targetOf(outcomeTarget, category, source);
    }

    public static String targetOf(@Nullable String outcomeTarget, @Nullable String category, SignalSource source) {
        if (outcomeTarget != null) {
            return outcomeTarget;
        }
        return category != null ? category : source.name().toLowerCase(Locale.ROOT);
    }
}
