package gg.modl.backend.punishment.type;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.service.ServerTimestampService;
import gg.modl.backend.settings.repository.JooqSettingsRepository;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.SqlTestDatabase;

public final class TestPunishmentDefaults {
    private static final String OWNER = "owner@example.com";

    private TestPunishmentDefaults() {
    }

    public static PunishmentDefaultSettingsService unsaved() {
        PunishmentDefaultSettingsService defaults = mock(PunishmentDefaultSettingsService.class);
        lenient().when(defaults.startsSilent(any())).thenCallRealMethod();
        return defaults;
    }

    public static PunishmentDefaultSettingsService on(SqlTestDatabase database) {
        SettingsDocumentService documents = new SettingsDocumentService(
            new JooqSettingsRepository(database.dsl(), database.insertIfAbsent(), database.upserts(), database.clock()),
            database.unitOfWork(), database.jsonColumns());
        return new PunishmentDefaultSettingsService(documents, database.unitOfWork(), mock(ServerTimestampService.class),
            mock(PanelActionAuditor.class));
    }

    public static void save(PunishmentDefaultSettingsService defaults, boolean silent) {
        defaults.replace(TestServers.server("Demo", OWNER), OWNER, defaults.versioned().version(),
            new PunishmentDefaultSettings(silent));
    }
}
