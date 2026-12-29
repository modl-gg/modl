package gg.modl.backend.punishment.type;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

public record PunishmentDurations(
    @Valid @Nullable OffenseLevelDurations low,
    @Valid @Nullable OffenseLevelDurations regular,
    @Valid @Nullable OffenseLevelDurations severe
) {
    public List<DurationDetail> configured() {
        return Stream.of(low, regular, severe)
            .filter(Objects::nonNull)
            .flatMap(levels -> levels.configured().stream())
            .toList();
    }

    public @Nullable DurationDetail getDuration(String severity, String offenseLevel) {
        OffenseLevelDurations severityDurations = getForSeverity(severity);
        return severityDurations != null ? severityDurations.getForOffenseLevel(offenseLevel) : null;
    }

    public @Nullable OffenseLevelDurations getForSeverity(String severity) {
        return SeverityLevel.select(severity, low, regular, severe);
    }
}
