package gg.modl.backend.retention.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;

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
        assertThat(settings.data()).isEqualTo(new DataRetentionSettings(30, 365, 10, 7, true, 90));
    }

    @Test
    void voiceRetentionPeriodsAreSavedAndAudited() {
        VersionedSettings<DataRetentionSettings> updated =
            service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(null, null, 30, 2, null, null));

        assertThat(updated.data()).isEqualTo(new DataRetentionSettings(30, 365, 30, 2, true, 90));
        assertThat(service.getDataRetentionSettings(kit.server())).isEqualTo(new DataRetentionSettings(30, 365, 30, 2, true, 90));
        assertThat(audits.entries()).containsExactly(new CommittedAudits.Entry(ACTOR,
            "Changed data retention: chat and command logs 30 days to 30 days, audit log 365 days to 365 days, voice clips 10 days to 30 days, voice logs 7 days to 2 days, ticket, appeal, and evidence files 90 days to 90 days"));
    }

    @Test
    void ticketAppealAndEvidenceFilesCanBeKeptOrGivenAnotherPeriod() {
        VersionedSettings<DataRetentionSettings> kept =
            service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(null, null, null, null, false, null));
        VersionedSettings<DataRetentionSettings> shorter =
            service.patchDataRetentionSettings(kit.server(), ACTOR, 1, new DataRetentionChange(null, null, null, null, true, 30));

        assertThat(kept.data()).isEqualTo(new DataRetentionSettings(30, 365, 10, 7, false, 90));
        assertThat(shorter.data()).isEqualTo(new DataRetentionSettings(30, 365, 10, 7, true, 30));
        assertThat(audits.entries()).extracting(CommittedAudits.Entry::description).satisfiesExactly(
            entry -> assertThat(entry).endsWith("ticket, appeal, and evidence files 90 days to kept until deleted"),
            entry -> assertThat(entry).endsWith("ticket, appeal, and evidence files kept until deleted to 30 days"));
    }

    @Test
    void storedValuesOutsideTheAllowedRangeAreClampedOnRead() {
        kit.store(TYPE, Map.of("chatLogDays", 0, "auditLogDays", 99_999));

        assertThat(service.getDataRetentionSettings(kit.server())).isEqualTo(new DataRetentionSettings(1, 3650, 10, 7, true, 90));
    }

    @Test
    void aDocumentWrittenBeforeAPeriodExistedReadsThatPeriodAsItsDefault() {
        kit.store(TYPE, Map.of("chatLogDays", 14));

        assertThat(service.getDataRetentionSettings(kit.server())).isEqualTo(new DataRetentionSettings(14, 365, 10, 7, true, 90));
    }

    @Test
    void aPatchOfADocumentWrittenBeforeAPeriodExistedStoresThatPeriodsDefault() {
        kit.store(TYPE, Map.of("chatLogDays", 14));

        service.patchDataRetentionSettings(kit.server(), ACTOR, 1, new DataRetentionChange(7, null, null, null, null, null));

        assertThat(kit.stored(TYPE)).containsEntry("chatLogDays", 7).containsEntry("auditLogDays", 365);
    }

    @Test
    void aPartialPatchKeepsTheOtherPeriod() {
        kit.store(TYPE, Map.of("chatLogDays", 14, "auditLogDays", 400));

        VersionedSettings<DataRetentionSettings> updated = service.patchDataRetentionSettings(kit.server(), ACTOR, 1, new DataRetentionChange(7, null, null, null, null, null));

        assertThat(updated.version()).isEqualTo(2);
        assertThat(updated.data()).isEqualTo(new DataRetentionSettings(7, 400, 10, 7, true, 90));
        assertThat(audits.entries()).containsExactly(new CommittedAudits.Entry(ACTOR,
            "Changed data retention: chat and command logs 14 days to 7 days, audit log 400 days to 400 days, voice clips 10 days to 10 days, voice logs 7 days to 7 days, ticket, appeal, and evidence files 90 days to 90 days"));
    }

    @Test
    void aOneDayPeriodIsAuditedInTheSingular() {
        service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(1, null, null, null, null, null));

        assertThat(audits.entries()).containsExactly(new CommittedAudits.Entry(ACTOR,
            "Changed data retention: chat and command logs 30 days to 1 day, audit log 365 days to 365 days, voice clips 10 days to 10 days, voice logs 7 days to 7 days, ticket, appeal, and evidence files 90 days to 90 days"));
    }

    @Test
    void aChangeWhoseAuditEntryFailsIsNotSaved() {
        doThrow(new IllegalStateException("audit down")).when(audits.auditor()).recordStaffAction(any(), any(), any());

        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(7, null, null, null, null, null)))
            .isInstanceOf(IllegalStateException.class);

        assertThat(kit.version(TYPE)).isZero();
    }

    @Test
    void periodsOutsideTheAllowedRangeAreRejected() {
        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(0, null, null, null, null, null))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(3651, null, null, null, null, null))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(null, 29, null, null, null, null))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(null, null, 366, null, null, null))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(null, null, null, 91, null, null))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.patchDataRetentionSettings(kit.server(), ACTOR, 0, new DataRetentionChange(null, null, null, null, null, 366))).isInstanceOf(ValidationException.class);
        assertThat(kit.version(TYPE)).isZero();
        verifyNoInteractions(audits.auditor());
    }
}
