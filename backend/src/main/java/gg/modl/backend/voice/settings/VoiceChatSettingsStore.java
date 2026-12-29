package gg.modl.backend.voice.settings;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.CachedSettingsDocument;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class VoiceChatSettingsStore {
    private final CachedSettingsDocument<VoiceChatSettings> settings;
    private final UnitOfWork unitOfWork;
    private final AtomicReference<Normalized> normalized = new AtomicReference<>();

    public VoiceChatSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.settings = new CachedSettingsDocument<>(SettingsType.VOICE_CHAT,
            SettingsCodec.withDefaults(VoiceChatSettings.class, () -> VoiceChatSettings.DEFAULTS), documents, unitOfWork);
        this.unitOfWork = unitOfWork;
    }

    public VersionedSettings<VoiceChatSettings> versioned() {
        VersionedSettings<VoiceChatSettings> stored = settings.versioned();
        Normalized cached = normalized.get();
        if (cached != null && cached.stored() == stored) {
            return cached.settings();
        }
        Normalized fresh = new Normalized(stored, normalized(stored));
        normalized.set(fresh);
        return fresh.settings();
    }

    public VersionedSettings<VoiceChatSettings> updateExpecting(long expectedVersion,
                                                                UnaryOperator<VoiceChatSettings> change,
                                                                Consumer<SettingsWrite<VoiceChatSettings>> inTheSameUnit) {
        return unitOfWork.write(() -> {
            SettingsWrite<VoiceChatSettings> written =
                settings.changeExpecting(expectedVersion, current -> change.apply(current.normalized()));
            SettingsWrite<VoiceChatSettings> normalized =
                new SettingsWrite<>(written.before().normalized(), normalized(written.after()));
            inTheSameUnit.accept(normalized);
            return normalized.after();
        });
    }

    private static VersionedSettings<VoiceChatSettings> normalized(VersionedSettings<VoiceChatSettings> stored) {
        return new VersionedSettings<>(stored.data().normalized(), stored.version(), stored.updatedAt());
    }

    private record Normalized(VersionedSettings<VoiceChatSettings> stored, VersionedSettings<VoiceChatSettings> settings) {
    }
}
