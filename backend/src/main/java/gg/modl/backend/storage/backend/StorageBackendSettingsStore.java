package gg.modl.backend.storage.backend;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.CachedSettingsDocument;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class StorageBackendSettingsStore {
    private final CachedSettingsDocument<StorageBackendSettings> document;

    public StorageBackendSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.document = new CachedSettingsDocument<>(SettingsType.STORAGE_BACKEND,
            SettingsCodec.withoutDefaults(StorageBackendSettings.class, () -> StorageBackendSettings.DEFAULTS), documents, unitOfWork);
    }

    public StorageBackendSettings current() {
        return document.current();
    }

    StorageBackendSettings update(UnaryOperator<StorageBackendSettings> change) {
        return document.update(change);
    }
}
