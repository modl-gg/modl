package gg.modl.backend.settings.service;

import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgement;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import java.util.List;

final class ReadyVoiceReports implements VoiceReportReadiness {
    static final ReadyVoiceReports INSTANCE = new ReadyVoiceReports();

    private ReadyVoiceReports() {
    }

    @Override
    public boolean transcriptionReady() {
        return true;
    }

    @Override
    public boolean analysisReady() {
        return true;
    }

    @Override
    public boolean voiceActionsSupported() {
        return true;
    }

    @Override
    public ProcessingAcknowledgements acknowledgements() {
        return new ProcessingAcknowledgements(List.of(new ProcessingAcknowledgement(AcknowledgementKind.REPORT_TRANSCRIPTION,
            AcknowledgementKind.REPORT_TRANSCRIPTION.textRevision(), "Owner", 0L, null)));
    }

    @Override
    public void acknowledge(String actorEmail, List<AcknowledgementInput> inputs) {
    }
}
