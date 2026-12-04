package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PunishmentTypeCacheManager {
    private static final String UNKNOWN_NAME = "Unknown";
    private static final Map<Integer, String> ADMINISTRATIVE_NAMES = administrativeNames();

    private volatile Map<Integer, String> namesByOrdinal = Collections.emptyMap();

    public void update(List<PunishmentTypesResponse.PunishmentTypeData> allTypes) {
        if (allTypes == null) return;
        Map<Integer, String> newNamesByOrdinal = new HashMap<>();
        allTypes.forEach(pt -> newNamesByOrdinal.put(pt.getOrdinal(), pt.getName()));
        namesByOrdinal = newNamesByOrdinal;
    }

    public String getNameByOrdinal(int ordinal) {
        String name = namesByOrdinal.get(ordinal);
        if (name != null) return name;
        String administrativeName = ADMINISTRATIVE_NAMES.get(ordinal);
        return administrativeName != null ? administrativeName : UNKNOWN_NAME;
    }

    private static Map<Integer, String> administrativeNames() {
        Map<Integer, String> names = new HashMap<>();
        names.put(PunishmentTypeClassifier.ORDINAL_KICK, "Kick");
        names.put(PunishmentTypeClassifier.ORDINAL_MUTE, "Mute");
        names.put(PunishmentTypeClassifier.ORDINAL_BAN, "Ban");
        names.put(PunishmentTypeClassifier.ORDINAL_SECURITY_BAN, "Security Ban");
        names.put(PunishmentTypeClassifier.ORDINAL_LINKED_BAN, "Linked Ban");
        names.put(PunishmentTypeClassifier.ORDINAL_BLACKLIST, "Blacklist");
        return Collections.unmodifiableMap(names);
    }
}
