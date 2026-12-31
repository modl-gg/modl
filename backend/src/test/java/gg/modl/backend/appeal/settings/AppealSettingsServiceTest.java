package gg.modl.backend.appeal.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.CommittedAudits;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppealSettingsServiceTest {
    private static final String TYPE = "appeals";
    private static final String ACTOR = "admin@example.com";

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private CommittedAudits audits;
    private AppealSettingsService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new AppealSettingsService(kit.documents(), audits.auditor());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void aNewServerNeedsCodesAndAllowsOneAppealPerPunishment() {
        VersionedSettings<AppealSettings> settings = service.getAppealSettingsState(kit.server());

        assertThat(settings.version()).isZero();
        assertThat(settings.data()).isEqualTo(new AppealSettings(true, 1));
    }

    @Test
    void aChangeKeepsTheOtherSettingAndIsAuditedOnce() {
        service.patchAppealSettings(kit.server(), ACTOR, 0, null, AppealSettings.UNLIMITED);
        VersionedSettings<AppealSettings> settings = service.patchAppealSettings(kit.server(), ACTOR, 1, false, null);

        assertThat(settings.data()).isEqualTo(new AppealSettings(false, AppealSettings.UNLIMITED));
        assertThat(audits.entries()).containsExactly(
            new CommittedAudits.Entry(ACTOR, "Changed appeal settings: code from the game on, appeals per punishment 1"
                + " to code from the game on, appeals per punishment unlimited"),
            new CommittedAudits.Entry(ACTOR, "Changed appeal settings: code from the game on, appeals per punishment unlimited"
                + " to code from the game off, appeals per punishment unlimited"));
    }

    @Test
    void anOutdatedVersionChangesNothing() {
        service.patchAppealSettings(kit.server(), ACTOR, 0, false, null);

        assertThatThrownBy(() -> service.patchAppealSettings(kit.server(), ACTOR, 0, true, null))
            .isInstanceOf(StaleClientVersionException.class);
        assertThat(service.getAppealSettings(kit.server()).isCodeRequired()).isFalse();
    }

    @Test
    void aLimitOutsideTheRangeIsRefusedAndAStoredOneIsClamped() {
        for (int limit : new int[] {-1, AppealSettings.MOST_APPEALS + 1}) {
            assertThatThrownBy(() -> service.patchAppealSettings(kit.server(), ACTOR, 0, null, limit))
                .isInstanceOfSatisfying(ValidationException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(AppealSettingsService.LIMIT_INVALID));
        }
        kit.store(TYPE, Map.of("appealsPerPunishment", 5_000));

        assertThat(service.getAppealSettings(kit.server())).isEqualTo(new AppealSettings(true, AppealSettings.MOST_APPEALS));
    }
}
