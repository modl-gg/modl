package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.transcription.TranscriptionFailures;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class VoiceReportSettingsRuleTest {
    private static final AIModerationSettings OFF = AIModerationSettings.builder().build();

    @Test
    void everyChoiceIsAllowedWhenEverythingIsReady() {
        AIModerationSettings next = OFF.toBuilder().reportTranscription(ReportTranscriptionMode.AUTO).analyzeVoiceReports(true)
            .allowAutomatedActionsFromVoice(true).build();

        assertDoesNotThrow(() -> VoiceReportSettingsRule.requireReady(OFF, next, SettingsFieldGroup.DATA_FLOW, ReadyVoiceReports.INSTANCE, List.of()));
    }

    @Test
    void transcriptionNeedsAReadyProviderAndTheAcknowledgement() {
        AIModerationSettings onOpen = OFF.toBuilder().reportTranscription(ReportTranscriptionMode.ON_OPEN).build();

        assertRefused(TranscriptionFailures.TRANSCRIPTION_NOT_CONFIGURED,
            () -> VoiceReportSettingsRule.requireReady(OFF, onOpen, SettingsFieldGroup.DATA_FLOW, new Readiness(false, true, true, false), List.of()));
        assertRefused(SettingsFailures.ACKNOWLEDGEMENT_REQUIRED,
            () -> VoiceReportSettingsRule.requireReady(OFF, onOpen, SettingsFieldGroup.DATA_FLOW, new Readiness(true, true, true, false), List.of()));
        assertDoesNotThrow(() -> VoiceReportSettingsRule.requireReady(OFF, onOpen, SettingsFieldGroup.DATA_FLOW, new Readiness(true, true, true, false),
            List.of(new AcknowledgementInput(AcknowledgementKind.REPORT_TRANSCRIPTION, AcknowledgementKind.REPORT_TRANSCRIPTION.textRevision()))));
    }

    @Test
    void voiceAnalysisAndVoiceActionsNeedTheirCapability() {
        assertRefused(VoiceReportSettingsRule.VOICE_ANALYSIS_NOT_READY, () -> VoiceReportSettingsRule.requireReady(OFF,
            OFF.toBuilder().analyzeVoiceReports(true).build(), SettingsFieldGroup.DATA_FLOW, new Readiness(true, false, true, true), List.of()));
        assertRefused(VoiceReportSettingsRule.VOICE_ACTIONS_UNSUPPORTED, () -> VoiceReportSettingsRule.requireReady(OFF,
            OFF.toBuilder().allowAutomatedActionsFromVoice(true).build(), SettingsFieldGroup.POLICY, new Readiness(true, true, false, true), List.of()));
    }

    @Test
    void choicesAlreadySavedStayWhenTheProviderStopsBeingReady() {
        AIModerationSettings saved = OFF.toBuilder().reportTranscription(ReportTranscriptionMode.AUTO).analyzeVoiceReports(true)
            .allowAutomatedActionsFromVoice(true).build();

        assertDoesNotThrow(() -> VoiceReportSettingsRule.requireReady(saved, saved, SettingsFieldGroup.DATA_FLOW, new Readiness(false, false, false, true), List.of()));
        assertDoesNotThrow(() -> VoiceReportSettingsRule.requireReady(saved, OFF, SettingsFieldGroup.DATA_FLOW, new Readiness(false, false, false, false), List.of()));
    }

    @Test
    void aNewTextAsksTheOwnerWhoAlreadyTranscribesAndNeverTheStaffWhoSaveThePolicy() {
        AIModerationSettings saved = OFF.toBuilder().reportTranscription(ReportTranscriptionMode.AUTO).build();
        Readiness outdated = new Readiness(true, true, true, false);

        assertRefused(SettingsFailures.ACKNOWLEDGEMENT_REQUIRED,
            () -> VoiceReportSettingsRule.requireReady(saved, saved, SettingsFieldGroup.DATA_FLOW, outdated, List.of()));
        assertDoesNotThrow(() -> VoiceReportSettingsRule.requireReady(saved, saved, SettingsFieldGroup.POLICY, outdated, List.of()));
        assertDoesNotThrow(() -> VoiceReportSettingsRule.requireReady(saved, OFF, SettingsFieldGroup.DATA_FLOW, outdated, List.of()));
    }

    private static void assertRefused(String code, Executable action) {
        BaseApplicationException refusal = assertThrows(BaseApplicationException.class, action);
        assertThat(refusal.getMachineCode()).isEqualTo(code);
    }

    private record Readiness(boolean transcriptionReady, boolean analysisReady, boolean voiceActionsSupported, boolean acknowledged)
        implements VoiceReportReadiness {
        @Override
        public ProcessingAcknowledgements acknowledgements() {
            return acknowledged ? ReadyVoiceReports.INSTANCE.acknowledgements() : new ProcessingAcknowledgements(List.of());
        }

        @Override
        public void acknowledge(String actorEmail, List<AcknowledgementInput> inputs) {
        }
    }
}
