package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityConnectionStore;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.service.SettingsDocumentService;
import org.springframework.stereotype.Component;

@Component
public class ScreeningSettingsStore extends CapabilityConnectionStore<ScreeningSettings> {
    public ScreeningSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        super(AiCapability.SCREENING, ScreeningSettings.class, () -> ScreeningSettings.EMPTY, documents, unitOfWork);
    }
}
