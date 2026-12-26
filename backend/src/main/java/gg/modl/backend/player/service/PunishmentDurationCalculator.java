package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.DurationDetail;
import gg.modl.backend.settings.data.OffenderLevel;
import gg.modl.backend.settings.data.OffenderThresholdSettings;
import gg.modl.backend.settings.data.PunishmentDurationResolver;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.data.SeverityLevel;
import gg.modl.backend.settings.service.OffenderThresholdSettingsService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PunishmentDurationCalculator {
    private static final String BAN = "ban";
    private static final String MUTE = "mute";
    private static final String KICK = "kick";
    private static final String UNKNOWN = "unknown";

    private final OffenderThresholdSettingsService thresholdSettingsService;
    private final PlayerStatusCalculator statusCalculator;

    public record DerivedLength(@Nullable Long duration, boolean permanent, String kind, OffenderLevel offenseLevel) {
    }

    public DerivedLength derive(PunishmentType type, @Nullable String severity, OffenderLevel level) {
        if (type.restrictsIdentity()) {
            return new DerivedLength(null, true, BAN, level);
        }
        if (type.isKick()) {
            return new DerivedLength(null, false, KICK, level);
        }
        DurationDetail detail = PunishmentDurationResolver.resolveDetail(type, SeverityLevel.normalize(severity), level.storedName());
        long millis = detail == null ? 0 : detail.toMilliseconds();
        boolean permanent = millis < 0 || (millis == 0 && OffenseLevels.escalates(type));
        return new DerivedLength(millis != 0 ? millis : null, permanent, kindOf(detail), level);
    }

    public OffenderLevel levelFromHistory(Server server, PunishmentType type, List<Punishment> existing) {
        OffenderThresholdSettings thresholds = thresholdSettingsService.getThresholdSettings(server);
        return OffenseLevels.fromHistory(thresholds, statusCalculator.calculateStatus(server, existing), type);
    }

    private static String kindOf(@Nullable DurationDetail detail) {
        if (detail == null) {
            return UNKNOWN;
        }
        if (detail.isBan()) {
            return BAN;
        }
        return detail.isMute() ? MUTE : KICK;
    }
}
