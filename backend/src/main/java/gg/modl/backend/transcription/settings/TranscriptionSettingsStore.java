package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityConnectionStore;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.service.SettingsDocumentService;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionSettingsStore extends CapabilityConnectionStore<TranscriptionSettings> {
    public TranscriptionSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        super(AiCapability.TRANSCRIPTION, TranscriptionSettings.class, () -> TranscriptionSettings.EMPTY, documents, unitOfWork);
    }
}
