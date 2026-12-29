package gg.modl.backend.punishment.type;

import gg.modl.backend.server.data.Server;
import org.jspecify.annotations.Nullable;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

public record PunishmentTypeLookup(Map<Integer, PunishmentType> liveByOrdinal, IntFunction<String> names, IntPredicate appealable) {
    public static final String UNKNOWN_NAME = "Unknown";

    public static PunishmentTypeLookup of(Server server, PunishmentTypeService service) {
        Map<Integer, PunishmentType> live = PunishmentTypeIndex.byOrdinal(service.getPunishmentTypes(server));
        return new PunishmentTypeLookup(
            live,
            ordinal -> service.getPunishmentTypeName(server, ordinal),
            ordinal -> live.containsKey(ordinal) ? live.get(ordinal).isAppealable() : service.isAppealable(server, ordinal));
    }

    @Nullable
    public PunishmentType live(int ordinal) {
        return liveByOrdinal.get(ordinal);
    }

    public boolean isAppealable(int ordinal) {
        return appealable.test(ordinal);
    }

    public String name(int ordinal) {
        return names.apply(ordinal);
    }
}
