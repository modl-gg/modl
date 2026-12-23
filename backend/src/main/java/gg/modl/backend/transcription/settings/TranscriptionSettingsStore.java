package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityConnectionStore;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionSettingsStore {
    private final CapabilityConnectionStore<TranscriptionSettings> store;

    public TranscriptionSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.store = new CapabilityConnectionStore<>(AiCapability.TRANSCRIPTION, TranscriptionSettings.class,
            () -> TranscriptionSettings.EMPTY, documents, unitOfWork);
    }

    public TranscriptionSettings current() {
        return store.current();
    }

    public TranscriptionSettings update(UnaryOperator<TranscriptionSettings> change) {
        return store.update(change);
    }

    public SettingsWrite<TranscriptionSettings> change(UnaryOperator<TranscriptionSettings> change) {
        return store.change(change);
    }
}
