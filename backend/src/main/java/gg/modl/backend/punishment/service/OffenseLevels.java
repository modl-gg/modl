package gg.modl.backend.punishment.service;

import gg.modl.backend.punishment.data.PunishmentData;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.enforcement.OffenderLevel;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettings;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.type.PunishmentCategory;
import gg.modl.backend.punishment.type.PunishmentType;
import org.jspecify.annotations.Nullable;

final class OffenseLevels {
    private OffenseLevels() {
    }

    @Nullable
    static OffenderLevel selectedIn(CreatePunishmentRequest request) {
        OffenderLevel selected = levelOf(request.status());
        if (selected != null || request.data() == null) {
            return selected;
        }
        return levelOf(request.data().get(PunishmentData.STATUS));
    }

    static boolean escalates(@Nullable PunishmentType type) {
        return type != null
            && !PunishmentCategory.isCoreOrdinal(type.getOrdinal())
            && !type.restrictsIdentity();
    }

    static OffenderLevel fromHistory(OffenderThresholdSettings thresholds, PlayerStatusCalculator.PlayerStatus status,
                                     PunishmentType type) {
        boolean social = type.isSocial();
        return thresholds.levelFor(social ? status.socialPoints() : status.gameplayPoints(), social);
    }

    @Nullable
    static OffenderLevel levelOf(@Nullable Object status) {
        return OffenderLevel.parse(status).orElse(null);
    }
}
