package gg.modl.backend.livemoderation.settings;

import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.http.AiScopeResolver;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LiveVoiceReadiness {
    private final TranscriptionSettingsService transcription;
    private final AiScopeResolver scopes;

    public boolean transcriptionReady() {
        return transcription.usable().isPresent();
    }

    public boolean everyoneAllowed() {
        return transcription.usable()
            .flatMap(connection -> scopes.resolve(connection.baseUrl()))
            .filter(AiResolvedScope.LOCAL::equals)
            .isPresent();
    }

    public boolean transcribesLocally() {
        return transcription.usable()
            .flatMap(connection -> scopes.known(connection.baseUrl()))
            .filter(AiResolvedScope.LOCAL::equals)
            .isPresent();
    }

    public ProcessingAcknowledgements acknowledgements() {
        return transcription.settings().effectiveAcknowledgements();
    }

    public void acknowledge(String actorEmail, List<AcknowledgementInput> inputs) {
        transcription.acknowledge(actorEmail, inputs);
    }
}
