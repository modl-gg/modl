package gg.modl.backend.hostedimport.mapping;

import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import org.jspecify.annotations.Nullable;
import java.util.Set;

final class LegacyModificationTypes {
    private static final Set<String> PARDONS = Set.of("REMOVE", "REVOKE");

    private LegacyModificationTypes() {
    }

    @Nullable
    static String current(@Nullable String sourceType) {
        return sourceType != null && PARDONS.contains(sourceType) ? PunishmentModificationType.MANUAL_PARDON.name() : sourceType;
    }
}
