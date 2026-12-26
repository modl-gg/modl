package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.settings.service.VoiceReportReadiness;
import gg.modl.backend.transcription.provider.TranscriptionCapabilities;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TranscriptionVoiceReportReadiness implements VoiceReportReadiness {
    private final TranscriptionSettingsService transcription;
    private final AiConnections connections;

    @Override
    public boolean transcriptionReady() {
        return transcription.usable().isPresent();
    }

    @Override
    public boolean analysisReady() {
        return transcriptionReady() && connections.state().ready().isPresent();
    }

    @Override
    public boolean voiceActionsSupported() {
        return transcription.usable()
            .filter(connection -> !transcription.settings().unscored(connection))
            .map(connection -> supportsActions(connection.provider().capabilities()))
            .orElse(false);
    }

    @Override
    public ProcessingAcknowledgements acknowledgements() {
        return transcription.settings().effectiveAcknowledgements();
    }

    @Override
    public void acknowledge(String actorEmail, List<AcknowledgementInput> inputs) {
        transcription.acknowledge(actorEmail, inputs);
    }

    static boolean supportsActions(TranscriptionCapabilities capabilities) {
        return capabilities.segmentTimestamps() && capabilities.speechProbability() && !capabilities.modelTranscriber();
    }
}
