package gg.modl.backend.punishment.type;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.server.service.ServerTimestampService;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.CachedSettingsDocument;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class PunishmentDefaultSettingsService {
    private final CachedSettingsDocument<PunishmentDefaultSettings> settings;
    private final UnitOfWork unitOfWork;
    private final ServerTimestampService serverTimestampService;
    private final PanelActionAuditor auditor;

    public PunishmentDefaultSettingsService(SettingsDocumentService documents, UnitOfWork unitOfWork,
                                            ServerTimestampService serverTimestampService, PanelActionAuditor auditor) {
        this.settings = new CachedSettingsDocument<>(SettingsType.PUNISHMENT_DEFAULTS,
            SettingsCodec.withoutDefaults(PunishmentDefaultSettings.class, () -> PunishmentDefaultSettings.ANNOUNCED),
            documents, unitOfWork);
        this.unitOfWork = unitOfWork;
        this.serverTimestampService = serverTimestampService;
        this.auditor = auditor;
    }

    public boolean silentByDefault() {
        return settings.current().silent();
    }

    public boolean startsSilent(PunishmentType type) {
        return silentByDefault() || type.silentByDefault();
    }

    public VersionedSettings<PunishmentDefaultSettings> versioned() {
        return settings.versioned();
    }

    public VersionedSettings<PunishmentDefaultSettings> replace(Server server, @Nullable String actorEmail, long expectedVersion,
                                                                PunishmentDefaultSettings replacement) {
        return unitOfWork.write(() -> {
            SettingsWrite<PunishmentDefaultSettings> write = settings.changeExpecting(expectedVersion, current -> replacement);
            if (!replacement.equals(write.before())) {
                serverTimestampService.updatePunishmentTypesTimestamp(server);
                auditor.recordStaffAction(server, actorEmail,
                    replacement.silent() ? "Made punishments silent by default" : "Made punishments public by default");
            }
            return write.after();
        });
    }
}
