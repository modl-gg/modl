package gg.modl.backend.settings.service;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.transcription.TranscriptionFailures;
import java.util.List;

final class VoiceReportSettingsRule {
    static final String VOICE_ANALYSIS_NOT_READY = "VOICE_ANALYSIS_NOT_READY";
    static final String VOICE_ACTIONS_UNSUPPORTED = "VOICE_ACTIONS_UNSUPPORTED";

    private VoiceReportSettingsRule() {
    }

    private static boolean turnsTranscriptionOn(AIModerationSettings current, AIModerationSettings next) {
        return next.getReportTranscription() != ReportTranscriptionMode.OFF && next.getReportTranscription() != current.getReportTranscription();
    }

    static void requireReady(AIModerationSettings current, AIModerationSettings next, SettingsFieldGroup group,
                             VoiceReportReadiness readiness, List<AcknowledgementInput> offered) {
        if (turnsTranscriptionOn(current, next) && !readiness.transcriptionReady()) {
            throw TranscriptionFailures.notConfigured();
        }
        if (group == SettingsFieldGroup.DATA_FLOW && next.getReportTranscription() != ReportTranscriptionMode.OFF) {
            requireAcknowledgement(readiness, offered);
        }
        if (next.isAnalyzeVoiceReports() && !current.isAnalyzeVoiceReports() && !readiness.analysisReady()) {
            throw new ConflictException("AI analysis and transcription must both be ready", VOICE_ANALYSIS_NOT_READY);
        }
        if (next.isAllowAutomatedActionsFromVoice() && !current.isAllowAutomatedActionsFromVoice() && !readiness.voiceActionsSupported()) {
            throw new ConflictException("The transcription provider does not support automated voice actions", VOICE_ACTIONS_UNSUPPORTED);
        }
    }

    private static void requireAcknowledgement(VoiceReportReadiness readiness, List<AcknowledgementInput> offered) {
        boolean offers = offered.stream().anyMatch(input -> input.kind() == AcknowledgementKind.REPORT_TRANSCRIPTION);
        if (!offers && !readiness.acknowledgements().holds(AcknowledgementKind.REPORT_TRANSCRIPTION)) {
            throw SettingsFailures.acknowledgementRequired(AcknowledgementKind.REPORT_TRANSCRIPTION.description());
        }
    }
}
