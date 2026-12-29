package gg.modl.backend.livemoderation.settings;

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
public class LiveModerationSettingsStore {
    private final CachedSettingsDocument<LiveModerationSettings> settings;
    private final UnitOfWork unitOfWork;

    public LiveModerationSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.settings = new CachedSettingsDocument<>(SettingsType.LIVE_MODERATION,
            SettingsCodec.withDefaults(LiveModerationSettings.class, () -> LiveModerationSettings.DEFAULTS), documents, unitOfWork);
        this.unitOfWork = unitOfWork;
    }

    public LiveModerationSettings current() {
        return settings.current();
    }

    public VersionedSettings<LiveModerationSettings> versioned() {
        return settings.versioned();
    }

    public VersionedSettings<LiveModerationSettings> updateExpecting(long expectedVersion,
                                                                     UnaryOperator<LiveModerationSettings> change,
                                                                     Consumer<SettingsWrite<LiveModerationSettings>> inTheSameUnit) {
        return unitOfWork.write(() -> {
            SettingsWrite<LiveModerationSettings> written = settings.changeExpecting(expectedVersion, change);
            inTheSameUnit.accept(written);
            return written.after();
        });
    }

    public SettingsWrite<LiveModerationSettings> change(UnaryOperator<LiveModerationSettings> change) {
        return settings.change(change);
    }
}
