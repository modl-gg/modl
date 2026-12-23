package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.settings.data.DataRetentionSettings;
import gg.modl.backend.support.CommittedAudits;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataRetentionSettingsServiceTest {
    private static final String TYPE = "dataRetention";
    private static final String ACTOR = "owner@example.com";

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private CommittedAudits audits;
    private DataRetentionSettingsService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        audits = CommittedAudits.in(kit.unitOfWork());
        service = new DataRetentionSettingsService(kit.documents(), audits.auditor());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void defaultsKeepChatLogsForThirtyDaysAndTheAuditLogForAYear() {
        VersionedSettings<DataRetentionSettings> settings = service.getDataRetentionSettingsState(kit.server());

        assertThat(settings.version()).isZero();
        assertThat(settings.data()).isEqualTo(new DataRetentionSettings(30, 365));
    }

    @Test
    void storedValuesOutsideTheAllowedRangeAreClampedOnRead() {
        kit.store(TYPE, Map.of("chatLogDays", 0, "auditLogDays", 99_999));

        assertThat(service.getDataRetentionSettings(kit.server())).isEqualTo(new DataRetentionSettings(1, 3650));
    }

    @Test
    void aDocumentWrittenBeforeAPeriodExistedReadsThatPeriodAsItsDefault() {
        kit.store(TYPE, Map.of("chatLogDays", 14));

        assertThat(service.getDataRetentionSettings(kit.server())).isEqualTo(new DataRetentionSettings(14, 365));
    }

    @Test
    void aPatchOfADocumentWrittenBeforeAPeriodExistedStoresThatPeriodsDefault() {
        kit.store(TYPE, Map.of("chatLogDays", 14));

        service.patchDataRetentionSettings(kit.server(), ACTOR, 1, 7, null);

        assertThat(kit.stored(TYPE)).containsEntry("chatLogDays", 7).containsEntry("auditLogDays", 365);
    }

    @Test
    void aPartialPatchKeepsTheOtherPeriod() {
        kit.store(TYPE, Map.of("chatLogDays", 14, "auditLogDays", 400));

        VersionedSettings<DataRetentionSettings> updated = service.patchDataRetentionSettings(kit.server(), ACTOR, 1, 7, null);

        assertThat(updated.version()).isEqualTo(2);
        assertThat(updated.data()).isEqualTo(new DataRetentionSettings(7, 400));
        assertThat(audits.entries()).containsExactly(new CommittedAudits.Entry(ACTOR,
            "Changed data retention: chat and command logs 14 days to 7 days, audit log 400 days to 400 days"));
    }

    @Test
    void aOneDayPeriodIsAuditedInTheSingular() {
        service.patchDataRetentionSettings(kit.server(), ACTOR, 0, 1, null);

        assertThat(audits.entries()).containsExactly(new CommittedAudits.Entry(ACTOR,
            "Changed data retention: chat and command logs 30 days to 1 day, audit log 365 days to 365 days"));
    }

    @Test
    void aChangeWhoseAuditEntryFailsIsNotSaved() {
        doThrow(new IllegalStateException("audit down")).when(audits.auditor()).recordStaffAction(any(), any(), any());

        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, 7, null))
            .isInstanceOf(IllegalStateException.class);

        assertThat(kit.version(TYPE)).isZero();
    }

    @Test
    void periodsOutsideTheAllowedRangeAreRejected() {
        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, 0, null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, 3651, null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, null, 29)).isInstanceOf(ValidationException.class);
        assertThat(kit.version(TYPE)).isZero();
        verifyNoInteractions(audits.auditor());
    }
}
