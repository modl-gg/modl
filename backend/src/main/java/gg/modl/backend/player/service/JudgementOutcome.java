package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum JudgementOutcome {
    CONFIRMED,
    PARDONED,
    ROLLED_BACK;

    static Optional<JudgementOutcome> of(@Nullable PunishmentModificationType type) {
        if (type == null) {
            return Optional.empty();
        }
        return switch (type) {
            case AUTOMATED_CONFIRMED -> Optional.of(CONFIRMED);
            case MANUAL_PARDON, APPEAL_ACCEPT -> Optional.of(PARDONED);
            case ROLLBACK -> Optional.of(ROLLED_BACK);
            case APPEAL_REJECT, APPEAL_DURATION_CHANGE, SYSTEM_PARDON, MANUAL_DURATION_CHANGE, SET_ALT_BLOCKING_TRUE,
                 SET_ALT_BLOCKING_FALSE, SET_WIPING_TRUE, SET_WIPING_FALSE, SET_VOICE_MUTE_TRUE, SET_VOICE_MUTE_FALSE ->
                Optional.empty();
        };
    }
}
