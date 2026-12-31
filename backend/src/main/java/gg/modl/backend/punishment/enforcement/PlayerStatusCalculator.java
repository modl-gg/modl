package gg.modl.backend.punishment.enforcement;

import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentDataView;
import gg.modl.backend.punishment.data.PunishmentState;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeIndex;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlayerStatusCalculator {
    private final PunishmentTypeService punishmentTypeService;
    private final OffenderThresholdSettingsService offenderThresholdSettingsService;
    private final Clock clock;

    public PlayerStatus calculateStatus(Server server, List<Punishment> punishments) {
        List<PunishmentType> types = punishmentTypeService.getPunishmentTypes(server);
        Map<Integer, PunishmentType> typesByOrdinal = PunishmentTypeIndex.byOrdinal(types);
        OffenderThresholdSettings thresholdSettings = offenderThresholdSettingsService.getThresholdSettings(server);
        long socialExpiryMs = thresholdSettings.getSocial().getPointExpiryMs();
        long gameplayExpiryMs = thresholdSettings.getGameplay().getPointExpiryMs();
        long now = clock.millis();

        PlayerStatus status = statusAt(thresholdSettings, 0, 0);
        for (Punishment punishment : punishments) {
            if (!countsTowardStanding(punishment) || punishment.isUnconfirmedJudgement()) {
                continue;
            }

            PunishmentType type = typesByOrdinal.get(punishment.getTypeOrdinal());
            if (type == null) {
                continue;
            }

            Instant effectiveExpiry = getEffectiveExpiry(punishment);
            if (effectiveExpiry != null) {
                long expiryMs = type.isSocial() ? socialExpiryMs : gameplayExpiryMs;
                if (effectiveExpiry.toEpochMilli() + expiryMs < now) {
                    continue;
                }
            }

            status = withPointsOf(status, type, punishment.data().severity(), thresholdSettings);
        }

        return status;
    }

    public PlayerStatus withPointsOf(PlayerStatus status, PunishmentType type, @Nullable String severity,
                                     OffenderThresholdSettings thresholds) {
        int points = type.getPointsForSeverity(severity != null ? severity : "regular");
        return statusAt(thresholds, status.socialPoints() + (type.isSocial() ? points : 0),
            status.gameplayPoints() + (type.isGameplay() ? points : 0));
    }

    private static PlayerStatus statusAt(OffenderThresholdSettings thresholds, int socialPoints, int gameplayPoints) {
        return new PlayerStatus(thresholds.socialLevel(socialPoints), thresholds.gameplayLevel(gameplayPoints), socialPoints,
            gameplayPoints);
    }

    public boolean isPunishmentActive(Punishment punishment) {
        if (!countsTowardStanding(punishment) || punishment.data().isUnstarted()) {
            return false;
        }

        Instant effectiveExpiry = getEffectiveExpiry(punishment);
        return effectiveExpiry == null || !effectiveExpiry.isBefore(now());
    }

    public boolean isPunishmentActiveOrUnstarted(Punishment punishment) {
        return isPunishmentActive(punishment) || punishment.isUnstarted();
    }

    public boolean holdsBan(List<Punishment> punishments) {
        return punishments.stream().anyMatch(punishment ->
            getEffectiveCategory(punishment) == ResolvedCategory.BAN && isPunishmentActiveOrUnstarted(punishment));
    }

    private boolean countsTowardStanding(Punishment punishment) {
        if (punishment.getTypeOrdinal() == Punishment.KICK_TYPE_ORDINAL) {
            return false;
        }

        if (punishment.data().asMap() == null) {
            return false;
        }

        return !punishment.hasEndedEnforcement();
    }

    public @Nullable Instant getEffectiveExpiry(Punishment punishment) {
        return PunishmentState.displayExpiry(punishment, now());
    }

    public ResolvedCategory getEffectiveCategory(Punishment punishment) {
        return punishment.enforcementCategory();
    }

    public boolean isPunishmentNaturallyExpired(Punishment punishment) {
        if (punishment.getStarted() == null) {
            return false;
        }

        if (punishment.getTypeOrdinal() == Punishment.KICK_TYPE_ORDINAL) {
            return false;
        }

        if (punishment.hasEndedEnforcement()) {
            return false;
        }

        Instant effectiveExpiry = getEffectiveExpiry(punishment);
        if (effectiveExpiry == null) {
            return false;
        }

        return effectiveExpiry.isBefore(now());
    }

    public boolean isStatWipeDue(Punishment punishment) {
        PunishmentDataView data = punishment.data();
        return data.wipeAfterExpiry() && !data.statWipeCompleted() && isPunishmentNaturallyExpired(punishment);
    }

    private Instant now() {
        return Instant.ofEpochMilli(clock.millis());
    }

    public record PlayerStatus(
        OffenderLevel social,
        OffenderLevel gameplay,
        int socialPoints,
        int gameplayPoints
    ) {
    }
}
