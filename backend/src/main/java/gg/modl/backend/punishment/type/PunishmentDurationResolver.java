package gg.modl.backend.punishment.type;

import org.jspecify.annotations.Nullable;

public final class PunishmentDurationResolver {
    private PunishmentDurationResolver() {
    }

    public static @Nullable DurationDetail resolveDetail(PunishmentType type, String severity, String offenseLevel) {
        DurationDetail detail = type.getDurationDetail(severity, offenseLevel);
        if (detail != null) {
            return detail;
        }
        return DefaultPunishmentTypes.find(type.getOrdinal())
            .map(defaultType -> defaultType.getDurationDetail(severity, offenseLevel))
            .orElse(null);
    }
}
