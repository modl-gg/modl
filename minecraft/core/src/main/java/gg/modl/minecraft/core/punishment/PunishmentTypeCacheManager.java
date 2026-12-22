package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PunishmentTypeCacheManager {
    private volatile Map<Integer, String> namesByOrdinal = Collections.emptyMap();

    public void update(List<PunishmentTypesResponse.PunishmentTypeData> allTypes) {
        if (allTypes == null) return;
        Map<Integer, String> newNamesByOrdinal = new HashMap<>();
        allTypes.forEach(pt -> newNamesByOrdinal.put(pt.getOrdinal(), pt.getName()));
        namesByOrdinal = newNamesByOrdinal;
    }

    public ChatText getNameByOrdinal(int ordinal, LocaleManager locale) {
        String name = namesByOrdinal.get(ordinal);
        return name != null ? ChatText.literal(name) : PunishmentKindText.ofOrdinal(locale, ordinal);
    }
}
