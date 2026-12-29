package gg.modl.backend.ai.capability;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.service.CachedSettingsDocument;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

public class CapabilityConnectionStore<D> {
    private final CachedSettingsDocument<D> document;

    protected CapabilityConnectionStore(AiCapability capability, Class<D> type, Supplier<D> defaults, SettingsDocumentService documents,
                                        UnitOfWork unitOfWork) {
        this.document = new CachedSettingsDocument<>(capability.connectionDocument(), SettingsCodec.withoutDefaults(type, defaults), documents,
            unitOfWork);
    }

    public D current() {
        return document.current();
    }

    public D update(UnaryOperator<D> change) {
        return document.update(change);
    }

    public SettingsWrite<D> change(UnaryOperator<D> change) {
        return document.change(change);
    }
}
