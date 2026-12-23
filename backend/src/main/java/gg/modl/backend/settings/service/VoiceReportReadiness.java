package gg.modl.backend.settings.service;

import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import java.util.List;

public interface VoiceReportReadiness {
    boolean transcriptionReady();

    boolean analysisReady();

    boolean voiceActionsSupported();

    ProcessingAcknowledgements acknowledgements();

    void acknowledge(String actorEmail, List<AcknowledgementInput> inputs);
}
