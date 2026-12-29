package gg.modl.backend.punishment.view;

import gg.modl.backend.punishment.data.MuteStanding;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.dto.response.PunishmentStanding;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.TestPunishmentTypes;
import java.util.List;
import java.util.Map;

public final class TestPunishmentViews {
    public static final PunishmentStanding ENDED = new PunishmentStanding(false, null, false, MuteStanding.NONE);

    private TestPunishmentViews() {
    }

    public static PunishmentView of(Punishment punishment, List<PunishmentType> types, Map<String, String> issuers,
                                    PunishmentStanding standing) {
        return PunishmentMapper.toPunishmentView(punishment,
            TestPunishmentTypes.lookupOf(types), issuers, standing);
    }

    public static PunishmentView of(Punishment punishment, List<PunishmentType> types) {
        return of(punishment, types, Map.of(), ENDED);
    }
}
