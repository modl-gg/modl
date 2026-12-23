package gg.modl.backend.settings.controller;

import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.proto.modl.v1.UpdateAIModerationSettingsRequest;
import java.util.LinkedHashMap;
import java.util.Map;

final class AiModerationRequestFields {
    private AiModerationRequestFields() {
    }

    static void requireWithin(UpdateAIModerationSettingsRequest request, SettingsFieldGroup group) {
        present(request).forEach((field, fieldGroup) -> {
            if (fieldGroup != group) {
                throw SettingsFailures.fieldOutsideGroup(field);
            }
        });
    }

    private static Map<String, SettingsFieldGroup> present(UpdateAIModerationSettingsRequest request) {
        Map<String, SettingsFieldGroup> present = new LinkedHashMap<>();
        if (request.hasEnableAiReview()) {
            present.put("enableAIReview", SettingsFieldGroup.POLICY);
        }
        if (request.hasEnableAutomatedActions()) {
            present.put("enableAutomatedActions", SettingsFieldGroup.POLICY);
        }
        if (request.getAiPunishmentConfigsCount() > 0) {
            present.put("aiPunishmentConfigs", SettingsFieldGroup.POLICY);
        }
        if (request.hasAllowAutomatedActionsFromVoice()) {
            present.put("allowAutomatedActionsFromVoice", SettingsFieldGroup.POLICY);
        }
        if (request.hasReportTranscription()) {
            present.put("reportTranscription", SettingsFieldGroup.DATA_FLOW);
        }
        if (request.hasAnalyzeVoiceReports()) {
            present.put("analyzeVoiceReports", SettingsFieldGroup.DATA_FLOW);
        }
        return present;
    }
}
