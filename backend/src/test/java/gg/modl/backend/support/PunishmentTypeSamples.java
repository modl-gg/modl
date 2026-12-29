package gg.modl.backend.support;

import gg.modl.backend.punishment.type.DurationDetail;
import gg.modl.backend.punishment.type.OffenseLevelDurations;
import gg.modl.backend.punishment.type.PunishmentDurations;
import gg.modl.backend.punishment.type.PunishmentType;

public final class PunishmentTypeSamples {
    private PunishmentTypeSamples() {
    }

    public static PunishmentType withEveryLength(PunishmentType type) {
        DurationDetail sevenDays = new DurationDetail(7, "days", "ban");
        OffenseLevelDurations lengths = new OffenseLevelDurations(sevenDays, sevenDays, sevenDays);
        return type.toBuilder().durations(new PunishmentDurations(lengths, lengths, lengths)).build();
    }
}
