package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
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

        assertDoesNotThrow(() -> VoiceReportSettingsRule.requireReady(OFF, next, ReadyVoiceReports.INSTANCE));
    }

    @Test
    void transcriptionNeedsAReadyProviderAndTheAcknowledgement() {
        AIModerationSettings onOpen = OFF.toBuilder().reportTranscription(ReportTranscriptionMode.ON_OPEN).build();

        assertRefused(TranscriptionFailures.TRANSCRIPTION_NOT_CONFIGURED,
            () -> VoiceReportSettingsRule.requireReady(OFF, onOpen, new Readiness(false, true, true, false)));
        assertRefused(SettingsFailures.ACKNOWLEDGEMENT_REQUIRED,
            () -> VoiceReportSettingsRule.requireReady(OFF, onOpen, new Readiness(true, true, true, false)));
    }

    @Test
    void voiceAnalysisAndVoiceActionsNeedTheirCapability() {
        assertRefused(VoiceReportSettingsRule.VOICE_ANALYSIS_NOT_READY, () -> VoiceReportSettingsRule.requireReady(OFF,
            OFF.toBuilder().analyzeVoiceReports(true).build(), new Readiness(true, false, true, true)));
        assertRefused(VoiceReportSettingsRule.VOICE_ACTIONS_UNSUPPORTED, () -> VoiceReportSettingsRule.requireReady(OFF,
            OFF.toBuilder().allowAutomatedActionsFromVoice(true).build(), new Readiness(true, true, false, true)));
    }

    @Test
    void choicesAlreadySavedStayWhenTheProviderStopsBeingReady() {
        AIModerationSettings saved = OFF.toBuilder().reportTranscription(ReportTranscriptionMode.AUTO).analyzeVoiceReports(true)
            .allowAutomatedActionsFromVoice(true).build();

        assertDoesNotThrow(() -> VoiceReportSettingsRule.requireReady(saved, saved, new Readiness(false, false, false, false)));
        assertDoesNotThrow(() -> VoiceReportSettingsRule.requireReady(saved, OFF, new Readiness(false, false, false, false)));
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
