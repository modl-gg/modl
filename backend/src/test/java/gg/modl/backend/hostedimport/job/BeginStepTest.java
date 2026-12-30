package gg.modl.backend.hostedimport.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.archive.HostedArchive;
import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.mapping.ArchiveIndex;
import gg.modl.backend.hostedimport.mapping.ImportContext;
import gg.modl.backend.hostedimport.mapping.RoleMapper;
import gg.modl.backend.hostedimport.mapping.SettingsImport.SettingsImportPlan;
import gg.modl.backend.hostedimport.mapping.StaffPlan;
import gg.modl.backend.hostedimport.model.ImportChoices;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportPhase;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.hostedimport.model.IssueLog;
import gg.modl.backend.hostedimport.model.RetentionChoice;
import gg.modl.backend.hostedimport.model.RetentionPlan;
import gg.modl.backend.hostedimport.repository.HostedImportStateRepository;
import gg.modl.backend.replay.settings.ReplayRetentionSettingsService;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.service.ImportedStaffAccounts;
import gg.modl.backend.support.TestServers;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BeginStepTest {
    @TempDir
    Path directory;

    @Test
    void aStopRequestedBeforeBeginLeavesTheRetentionSettingsUnchanged() throws Exception {
        HostedArchiveFixture fixture = new HostedArchiveFixture();
        ArchiveIndex index = ImportTestContexts.index(fixture, directory.resolve("index"));
        ImportEligibility eligibility = mock(ImportEligibility.class);
        when(eligibility.dataBlockers(any())).thenReturn(List.of());
        DataRetentionSettingsService dataRetention = mock(DataRetentionSettingsService.class);
        ReplayRetentionSettingsService replayRetention = mock(ReplayRetentionSettingsService.class);
        ImportedStaffAccounts staffAccounts = mock(ImportedStaffAccounts.class);
        HostedImportStateRepository stateRepository = mock(HostedImportStateRepository.class);
        ImportPlanFactory planFactory = mock(ImportPlanFactory.class);
        when(planFactory.liveTicketCollisions(any(), any())).thenReturn(Map.of());
        RecordUnits units = mock(RecordUnits.class);
        ImportArchiveFiles files = mock(ImportArchiveFiles.class);
        when(files.shortfall(anyLong())).thenReturn(0L);
        Server server = TestServers.server("Server", "owner@example.com");
        ImportContext context = ImportTestContexts.context(index);
        RoleMapper roles = new RoleMapper(context, List.of(), Set.of(), Set.of());
        ImportPlan plan = new ImportPlan(context, new SettingsImportPlan(Optional.empty(), context.types(), Map.of(), null, Set.of(), Set.of()), roles,
            StaffPlan.of(index, context.ids(), "owner@example.com", roles));
        ImportJob job = ImportJob.started("aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11", ImportSource.UPLOAD, null, 1, null, ImportTestContexts.NOW)
            .withStatus(ImportStatus.APPLYING).withPhase(ImportPhase.BEGIN);
        Path archivePath = fixture.write(directory);
        BeginStep step = new BeginStep(eligibility, dataRetention, replayRetention, staffAccounts, stateRepository, planFactory);

        try (HostedArchive archive = HostedArchive.open(archivePath)) {
            PhaseRun run = PhaseRun.builder()
                .job(job).server(server).ownerEmail("owner@example.com").archive(archive).plan(plan)
                .choices(new ImportChoices(Set.of(), false, new RetentionPlan(RetentionChoice.STANDARD, 30, 365, true, 10, false, 0, 0, 0, 0)))
                .units(units).files(files).stopRequested(() -> true).build();

            assertThatThrownBy(() -> step.run(run))
                .isInstanceOfSatisfying(ImportFailure.class, failure -> assertThat(failure.reason())
                    .isEqualTo(ImportReason.CANCELLED));
        }

        verify(units, never()).commitState(anyString(), anyLong(), any(IssueLog.class), any(Runnable.class));
        verifyNoInteractions(dataRetention, replayRetention, staffAccounts);
        verify(stateRepository, never()).saveAliases(any());
    }
}
