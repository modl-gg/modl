package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.settings.service.CachedSettingsDocument;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionSettingsStore {
    private final CachedSettingsDocument<TranscriptionSettings> document;

    public TranscriptionSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.document = new CachedSettingsDocument<>(AiCapability.TRANSCRIPTION.connectionDocument(),
            SettingsCodec.of(TranscriptionSettings.class, () -> TranscriptionSettings.EMPTY), documents, unitOfWork);
    }

    public TranscriptionSettings current() {
        return document.current();
    }

    public TranscriptionSettings update(UnaryOperator<TranscriptionSettings> change) {
        return document.update(change);
    }

    public SettingsWrite<TranscriptionSettings> change(UnaryOperator<TranscriptionSettings> change) {
        return document.change(change);
    }
}
