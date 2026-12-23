package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.settings.service.CachedSettingsDocument;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class ScreeningSettingsStore {
    private final CachedSettingsDocument<ScreeningSettings> document;

    public ScreeningSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.document = new CachedSettingsDocument<>(AiCapability.SCREENING.connectionDocument(),
            SettingsCodec.of(ScreeningSettings.class, () -> ScreeningSettings.EMPTY), documents, unitOfWork);
    }

    public ScreeningSettings current() {
        return document.current();
    }

    public ScreeningSettings update(UnaryOperator<ScreeningSettings> change) {
        return document.update(change);
    }

    public SettingsWrite<ScreeningSettings> change(UnaryOperator<ScreeningSettings> change) {
        return document.change(change);
    }
}
