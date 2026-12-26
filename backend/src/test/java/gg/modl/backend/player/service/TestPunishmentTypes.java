package gg.modl.backend.player.service;

import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.PunishmentTypeIndex;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class TestPunishmentTypes {
    private TestPunishmentTypes() {
    }

    static PunishmentTypeLookup lookupOf(List<PunishmentType> types) {
        Map<Integer, PunishmentType> live = PunishmentTypeIndex.byOrdinal(types);
        return new PunishmentTypeLookup(live,
            ordinal -> Optional.ofNullable(live.get(ordinal)).map(PunishmentType::getName).orElse(PunishmentTypeLookup.UNKNOWN_NAME),
            ordinal -> live.containsKey(ordinal) && live.get(ordinal).isAppealable());
    }
}
