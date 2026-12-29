package gg.modl.backend.ai.connection;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityConnectionStore;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.service.SettingsDocumentService;
import org.springframework.stereotype.Component;

@Component
public class AiSettingsStore extends CapabilityConnectionStore<AiProviderSettings> {
    public AiSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        super(AiCapability.CHAT, AiProviderSettings.class, () -> AiProviderSettings.EMPTY, documents, unitOfWork);
    }
}
