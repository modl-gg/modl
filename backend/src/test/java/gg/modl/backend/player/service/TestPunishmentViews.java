package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.MuteStanding;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.dto.response.PunishmentStanding;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.PunishmentTypeIndex;
import java.util.List;
import java.util.Map;

public final class TestPunishmentViews {
    public static final PunishmentStanding ENDED = new PunishmentStanding(false, null, false, MuteStanding.NONE);

    private TestPunishmentViews() {
    }

    public static PunishmentView of(Punishment punishment, List<PunishmentType> types, Map<String, String> issuers,
                                    PunishmentStanding standing) {
        return PunishmentMapper.toPunishmentView(punishment,
            PunishmentTypeLookup.ofLiveTypes(PunishmentTypeIndex.byOrdinal(types)), issuers, standing);
    }

    public static PunishmentView of(Punishment punishment, List<PunishmentType> types) {
        return of(punishment, types, Map.of(), ENDED);
    }
}
