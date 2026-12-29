package gg.modl.backend.punishment.type;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class TestPunishmentTypes {
    private TestPunishmentTypes() {
    }

    public static PunishmentTypeLookup lookupOf(List<PunishmentType> types) {
        Map<Integer, PunishmentType> live = PunishmentTypeIndex.byOrdinal(types);
        return new PunishmentTypeLookup(live,
            ordinal -> Optional.ofNullable(live.get(ordinal)).map(PunishmentType::getName).orElse(PunishmentTypeLookup.UNKNOWN_NAME),
            ordinal -> live.containsKey(ordinal) && live.get(ordinal).isAppealable());
    }
}
