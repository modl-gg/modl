package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.data.ReplayRetentionSettings;
import gg.modl.backend.support.CommittedAudits;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReplayRetentionSettingsServiceTest {
    private static final String TYPE = "replayRetention";
    private static final String ACTOR = "admin@example.com";

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private CommittedAudits audits;
    private ReplayRetentionSettingsService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new ReplayRetentionSettingsService(kit.documents(), audits.auditor());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void getReplayRetentionSettingsDefaultsToEnabledTenDays() {
        VersionedSettings<ReplayRetentionSettings> settings = service.getReplayRetentionSettingsState(kit.server());

        assertThat(settings.version()).isZero();
        assertThat(settings.data().isEnabled()).isTrue();
        assertThat(settings.data().getDays()).isEqualTo(10);
    }

    @Test
    void aDisabledPolicyStillRefusesDaysAboveTheMaximum() {
        kit.store(TYPE, Map.of("enabled", false, "days", 7));

        assertThatThrownBy(() -> service.patchReplayRetentionSettings(kit.server(), ACTOR, 1, null, 400))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(ReplayRetentionSettingsService.DAYS_INVALID));

        assertThat(kit.version(TYPE)).isEqualTo(1);
        assertThat(kit.stored(TYPE)).containsEntry("enabled", false).containsEntry("days", 7);
    }

    @Test
    void turningRetentionOffKeepsTheStoredDays() {
        kit.store(TYPE, Map.of("enabled", true, "days", 30));

        VersionedSettings<ReplayRetentionSettings> settings = service.patchReplayRetentionSettings(kit.server(), ACTOR, 1, false, null);

        assertThat(settings.data().isEnabled()).isFalse();
        assertThat(settings.data().getDays()).isEqualTo(30);
    }

    @Test
    void aRetriedChangeIsAuditedOnceWithThePreviousValue() {
        kit.store(TYPE, Map.of("enabled", true, "days", 14));

        service.patchReplayRetentionSettings(kit.server(), ACTOR, 1, null, 30);

        assertThat(audits.entries())
            .containsExactly(new CommittedAudits.Entry(ACTOR, "Changed replay retention: 14 days to 30 days"));
    }

    @Test
    void aOneDayPeriodIsAuditedInTheSingular() {
        service.patchReplayRetentionSettings(kit.server(), ACTOR, 0, null, 1);

        assertThat(audits.entries())
            .containsExactly(new CommittedAudits.Entry(ACTOR, "Changed replay retention: 10 days to 1 day"));
    }

    @Test
    void getReplayRetentionSettingsMergesPartialDataWithDefaults() {
        kit.store(TYPE, Map.of("days", 14));

        ReplayRetentionSettings settings = service.getReplayRetentionSettings(kit.server());

        assertThat(settings.isEnabled()).isTrue();
        assertThat(settings.getDays()).isEqualTo(14);
    }

    @Test
    void patchReplayRetentionSettingsRejectsEnabledZeroDays() {
        assertRejected(true, 0);
    }

    @Test
    void patchReplayRetentionSettingsRejectsEnabledNegativeDays() {
        assertRejected(true, -5);
    }

    @Test
    void patchReplayRetentionSettingsRejectsEnabledDaysAboveMax() {
        assertRejected(true, 366);
    }

    @Test
    void patchReplayRetentionSettingsRejectsDisabledZeroDays() {
        assertRejected(false, 0);
    }

    @Test
    void patchReplayRetentionSettingsRejectsDisabledNegativeDays() {
        assertRejected(false, -3);
    }

    @Test
    void getReplayRetentionSettingsNormalizesStoredZeroDaysToMinimum() {
        kit.store(TYPE, Map.of("enabled", true, "days", 0));

        assertThat(service.getReplayRetentionSettings(kit.server()).getDays()).isEqualTo(1);
    }

    @Test
    void getReplayRetentionSettingsNormalizesStoredDaysAboveMaxToMaximum() {
        kit.store(TYPE, Map.of("enabled", true, "days", 500));

        assertThat(service.getReplayRetentionSettings(kit.server()).getDays()).isEqualTo(365);
    }

    private void assertRejected(boolean enabled, int days) {
        assertThatThrownBy(() -> service.patchReplayRetentionSettings(kit.server(), ACTOR, 0, enabled, days))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(ReplayRetentionSettingsService.DAYS_INVALID));
        assertThat(kit.version(TYPE)).isZero();
        verifyNoInteractions(audits.auditor());
    }
}
