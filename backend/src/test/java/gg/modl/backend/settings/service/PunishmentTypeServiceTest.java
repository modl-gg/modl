package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.player.service.MuteRuleChangePublisher;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.settings.data.DefaultPunishmentTypes;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.support.PunishmentTypeSamples;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PunishmentTypeServiceTest {
    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private PunishmentTypeCatalog catalog;
    private PunishmentTypeService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        catalog = kit.catalog();
        service = new PunishmentTypeService(catalog);
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void readingBeforeSeedingShowsTheDefaultsWithoutWritingThem() {
        assertThat(service.getPunishmentTypes(kit.server())).isEqualTo(DefaultPunishmentTypes.getAll());
        assertThat(kit.settingsRepository().find(PunishmentTypeCatalog.TYPES_SETTINGS_TYPE)).isEmpty();
    }

    @Test
    void readsInsideAReadUnitNeverTryToWrite() {
        assertThat(kit.unitOfWork().read(() -> service.getPunishmentTypes(kit.server()))).isNotEmpty();
    }

    @Test
    void aDeletedTypeKeepsItsNameAndAppealabilityButNotItsDefinition() {
        PunishmentTypeEditor editor =
            new PunishmentTypeEditor(catalog, kit.timestamps(), kit.unitOfWork(), mock(AIModerationSettingsService.class),
                mock(MuteRuleChangePublisher.class), mock(PermissionService.class), mock(PanelActionAuditor.class));
        PunishmentType created = editor.createPunishmentType(kit.server(), null, PunishmentTypeSamples.withEveryLength(PunishmentType.builder()
            .name("Griefing").category("Gameplay").appealable(true).build()));
        assertThat(service.getPunishmentTypeByOrdinal(kit.server(), created.getOrdinal())).contains(created);

        editor.deletePunishmentType(kit.server(), null, created.getOrdinal());

        assertThat(service.getPunishmentTypeName(kit.server(), created.getOrdinal())).isEqualTo("Griefing (deleted)");
        assertThat(service.getPunishmentTypeByOrdinal(kit.server(), created.getOrdinal())).isEmpty();
        assertThat(service.isAppealable(kit.server(), created.getOrdinal())).isTrue();
    }
}
