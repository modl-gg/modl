package gg.modl.minecraft.api;

import java.util.Map;

public interface RebuildablePunishmentTypeClassifier extends PunishmentTypeClassifier {
    void replace(Map<Integer, PunishmentTypeClassification> types);
}
