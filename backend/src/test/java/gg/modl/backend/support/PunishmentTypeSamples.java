package gg.modl.backend.support;

import gg.modl.backend.settings.data.DurationDetail;
import gg.modl.backend.settings.data.OffenseLevelDurations;
import gg.modl.backend.settings.data.PunishmentDurations;
import gg.modl.backend.settings.data.PunishmentType;

public final class PunishmentTypeSamples {
    private PunishmentTypeSamples() {
    }

    public static PunishmentType withEveryLength(PunishmentType type) {
        DurationDetail sevenDays = new DurationDetail(7, "days", "ban");
        OffenseLevelDurations lengths = new OffenseLevelDurations(sevenDays, sevenDays, sevenDays);
        return type.toBuilder().durations(new PunishmentDurations(lengths, lengths, lengths)).build();
    }
}
