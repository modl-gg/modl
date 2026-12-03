package gg.modl.minecraft.api;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class RegistryPunishmentTypeClassifier implements RebuildablePunishmentTypeClassifier {

    private volatile Map<Integer, PunishmentTypeClassification> registry = Collections.emptyMap();
    private volatile boolean populated = false;

    @Override
    public void replace(Map<Integer, PunishmentTypeClassification> types) {
        registry = Collections.unmodifiableMap(new HashMap<>(types));
        populated = true;
    }

    @Override
    public boolean isPopulated() {
        return populated;
    }

    @Override
    public boolean isBan(int ordinal) {
        PunishmentTypeClassification classification = registry.get(ordinal);
        if (classification != null) return classification.isBan();
        return ordinal >= ORDINAL_BAN && ordinal <= ORDINAL_BLACKLIST;
    }

    @Override
    public boolean isMute(int ordinal) {
        PunishmentTypeClassification classification = registry.get(ordinal);
        if (classification != null) return classification.isMute();
        return ordinal == ORDINAL_MUTE;
    }

    @Override
    public boolean isKick(int ordinal) {
        return ordinal == ORDINAL_KICK;
    }
}
