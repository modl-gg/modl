package gg.modl.minecraft.core.punishment;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gg.modl.minecraft.api.PunishmentTypeClassification;
import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.RebuildablePunishmentTypeClassifier;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

public final class PunishmentTypeParser {
    private PunishmentTypeParser() {}
    private static final Gson gson = new Gson();
    private static final PunishmentTypeClassification BAN = new PunishmentTypeClassification(true, false),
            MUTE = new PunishmentTypeClassification(false, true), NEITHER = new PunishmentTypeClassification(false, false);
    private static final String[] SEVERITY_LEVELS = {"low", "regular", "severe"}, OFFENSE_LEVELS = {"first", "medium", "habitual"};
    private static final int MAX_ADMINISTRATIVE_ORDINAL = PunishmentTypeClassifier.ORDINAL_BLACKLIST;

    public static void populate(RebuildablePunishmentTypeClassifier classifier, List<PunishmentTypesResponse.PunishmentTypeData> types) {
        classifier.replace(classify(types));
    }

    static Map<Integer, PunishmentTypeClassification> classify(List<PunishmentTypesResponse.PunishmentTypeData> types) {
        Map<Integer, PunishmentTypeClassification> classifications = administrativeTypes();
        for (PunishmentTypesResponse.PunishmentTypeData type : types) {
            int ordinal = type.getOrdinal();
            if (ordinal <= MAX_ADMINISTRATIVE_ORDINAL) continue;
            classifications.put(ordinal, classifyCustomType(type));
        }
        return classifications;
    }

    private static Map<Integer, PunishmentTypeClassification> administrativeTypes() {
        Map<Integer, PunishmentTypeClassification> classifications = new HashMap<>();
        classifications.put(PunishmentTypeClassifier.ORDINAL_KICK, NEITHER);
        classifications.put(PunishmentTypeClassifier.ORDINAL_MUTE, MUTE);
        classifications.put(PunishmentTypeClassifier.ORDINAL_BAN, BAN);
        classifications.put(PunishmentTypeClassifier.ORDINAL_SECURITY_BAN, BAN);
        classifications.put(PunishmentTypeClassifier.ORDINAL_LINKED_BAN, BAN);
        classifications.put(PunishmentTypeClassifier.ORDINAL_BLACKLIST, BAN);
        return classifications;
    }

    private static PunishmentTypeClassification classifyCustomType(PunishmentTypesResponse.PunishmentTypeData type) {
        if (Boolean.TRUE.equals(type.getPermanentUntilSkinChange())
                || Boolean.TRUE.equals(type.getPermanentUntilUsernameChange())) {
            return BAN;
        }
        Object durations = type.getDurations();
        return durations == null ? NEITHER : parseDurations(durations);
    }

    private static PunishmentTypeClassification parseDurations(Object durations) {
        boolean hasBan = false;
        boolean hasMute = false;

        try {
            JsonElement element = gson.toJsonTree(durations);
            if (!element.isJsonObject()) return NEITHER;

            JsonObject durationsObj = element.getAsJsonObject();
            for (String severity : SEVERITY_LEVELS) {
                if (!durationsObj.has(severity) || !durationsObj.get(severity).isJsonObject()) continue;
                JsonObject severityObj = durationsObj.getAsJsonObject(severity);

                for (String offenseLevel : OFFENSE_LEVELS) {
                    if (!severityObj.has(offenseLevel) || !severityObj.get(offenseLevel).isJsonObject()) continue;
                    JsonObject durationDetail = severityObj.getAsJsonObject(offenseLevel);

                    if (durationDetail.has("type")) {
                        String typeStr = durationDetail.get("type").getAsString().toLowerCase(Locale.ROOT);
                        if (typeStr.contains("ban")) hasBan = true;
                        if (typeStr.contains("mute")) hasMute = true;
                    }
                }
            }
        } catch (Exception e) {
            Logger.getLogger("modl").warning("Failed to parse punishment durations: " + e.getMessage());
        }

        return new PunishmentTypeClassification(hasBan, hasMute);
    }
}
