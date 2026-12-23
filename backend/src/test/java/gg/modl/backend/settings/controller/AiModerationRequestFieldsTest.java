package gg.modl.backend.settings.controller;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.proto.modl.v1.AIPunishmentConfigRequest;
import gg.modl.proto.modl.v1.ReportTranscriptionMode;
import gg.modl.proto.modl.v1.UpdateAIModerationSettingsRequest;
import org.junit.jupiter.api.Test;

class AiModerationRequestFieldsTest {

    @Test
    void thePolicyRouteTakesThePolicyFieldsOnly() {
        UpdateAIModerationSettingsRequest policy = UpdateAIModerationSettingsRequest.newBuilder()
            .setEnableAiReview(true)
            .setEnableAutomatedActions(true)
            .putAiPunishmentConfigs("6", AIPunishmentConfigRequest.newBuilder().setId("6").build())
            .setAllowAutomatedActionsFromVoice(true)
            .build();

        assertThatCode(() -> AiModerationRequestFields.requireWithin(policy, SettingsFieldGroup.POLICY)).doesNotThrowAnyException();
        refused(policy, SettingsFieldGroup.DATA_FLOW);
        refused(UpdateAIModerationSettingsRequest.newBuilder().setAnalyzeVoiceReports(true).build(), SettingsFieldGroup.POLICY);
        refused(UpdateAIModerationSettingsRequest.newBuilder()
            .setReportTranscription(ReportTranscriptionMode.REPORT_TRANSCRIPTION_MODE_AUTO).build(), SettingsFieldGroup.POLICY);
    }

    @Test
    void theDataFlowRouteTakesTheDataFlowFieldsOnly() {
        UpdateAIModerationSettingsRequest dataFlow = UpdateAIModerationSettingsRequest.newBuilder()
            .setReportTranscription(ReportTranscriptionMode.REPORT_TRANSCRIPTION_MODE_ON_OPEN)
            .setAnalyzeVoiceReports(false)
            .setExpectedVersion(3)
            .build();

        assertThatCode(() -> AiModerationRequestFields.requireWithin(dataFlow, SettingsFieldGroup.DATA_FLOW)).doesNotThrowAnyException();
        refused(UpdateAIModerationSettingsRequest.newBuilder().setAllowAutomatedActionsFromVoice(false).build(),
            SettingsFieldGroup.DATA_FLOW);
        refused(UpdateAIModerationSettingsRequest.newBuilder().setEnableAiReview(false).build(), SettingsFieldGroup.DATA_FLOW);
    }

    private static void refused(UpdateAIModerationSettingsRequest request, SettingsFieldGroup group) {
        assertThatThrownBy(() -> AiModerationRequestFields.requireWithin(request, group))
            .isInstanceOf(ValidationException.class)
            .extracting("machineCode")
            .isEqualTo(SettingsFailures.SETTINGS_FIELD_OUTSIDE_GROUP);
    }
}
