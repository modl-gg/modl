package gg.modl.backend.punishment.data;

import gg.modl.backend.punishment.type.PunishmentType;
import org.jspecify.annotations.Nullable;
import java.util.Locale;
import java.util.function.Predicate;

public enum PunishmentToggleOption {
    ALT_BLOCKING(PunishmentData.ALT_BLOCKING, "alt-blocking", PunishmentType::isCanBeAltBlocking),
    STAT_WIPE(PunishmentData.WIPE_AFTER_EXPIRY, "stat wipe", PunishmentType::isCanBeStatWiping),
    VOICE(PunishmentData.VOICE_MUTE, "voice", PunishmentType::offersVoiceToggle);

    private final String dataKey;
    private final String displayName;
    private final Predicate<PunishmentType> offeredBy;

    PunishmentToggleOption(String dataKey, String displayName, Predicate<PunishmentType> offeredBy) {
        this.dataKey = dataKey;
        this.displayName = displayName;
        this.offeredBy = offeredBy;
    }

    public boolean isOfferedBy(PunishmentType type) {
        return !type.restrictsIdentity() && offeredBy.test(type);
    }

    public String dataKey() {
        return dataKey;
    }

    public String displayName() {
        return displayName;
    }

    @Nullable
    public static PunishmentToggleOption from(String option) {
        if (option == null || option.isBlank()) {
            return null;
        }
        try {
            return PunishmentToggleOption.valueOf(option.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
