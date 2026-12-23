package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityConnectionStore;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class ScreeningSettingsStore {
    private final CapabilityConnectionStore<ScreeningSettings> store;

    public ScreeningSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.store = new CapabilityConnectionStore<>(AiCapability.SCREENING, ScreeningSettings.class, () -> ScreeningSettings.EMPTY,
            documents, unitOfWork);
    }

    public ScreeningSettings current() {
        return store.current();
    }

    public ScreeningSettings update(UnaryOperator<ScreeningSettings> change) {
        return store.update(change);
    }

    public SettingsWrite<ScreeningSettings> change(UnaryOperator<ScreeningSettings> change) {
        return store.change(change);
    }
}
