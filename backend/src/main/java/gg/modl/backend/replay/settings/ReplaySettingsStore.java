package gg.modl.backend.replay.settings;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.CachedSettingsDocument;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class ReplaySettingsStore {
    private final CachedSettingsDocument<ReplaySettings> settings;
    private final UnitOfWork unitOfWork;

    public ReplaySettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.settings = new CachedSettingsDocument<>(SettingsType.REPLAYS,
            SettingsCodec.withDefaults(ReplaySettings.class, () -> ReplaySettings.DEFAULTS), documents, unitOfWork);
        this.unitOfWork = unitOfWork;
    }

    public VersionedSettings<ReplaySettings> versioned() {
        return normalized(settings.versioned());
    }

    public VersionedSettings<ReplaySettings> updateExpecting(long expectedVersion, UnaryOperator<ReplaySettings> change,
                                                             Consumer<SettingsWrite<ReplaySettings>> inTheSameUnit) {
        return unitOfWork.write(() -> {
            SettingsWrite<ReplaySettings> written = settings.changeExpecting(expectedVersion, change);
            SettingsWrite<ReplaySettings> normalized =
                new SettingsWrite<>(written.before().normalized(), normalized(written.after()));
            inTheSameUnit.accept(normalized);
            return normalized.after();
        });
    }

    private static VersionedSettings<ReplaySettings> normalized(VersionedSettings<ReplaySettings> stored) {
        return new VersionedSettings<>(stored.data().normalized(), stored.version(), stored.updatedAt());
    }
}
