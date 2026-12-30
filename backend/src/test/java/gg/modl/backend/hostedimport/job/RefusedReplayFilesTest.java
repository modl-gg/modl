package gg.modl.backend.hostedimport.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.failure.ConstraintViolations;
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
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportPhase;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.hostedimport.model.RetentionChoice;
import gg.modl.backend.hostedimport.model.RetentionPlan;
import gg.modl.backend.hostedimport.repository.HostedImportStateRepository;
import gg.modl.backend.hostedimport.storage.ImportedReplayFiles;
import gg.modl.backend.hostedimport.storage.ReplayFileVerdict;
import gg.modl.backend.log.repository.ChatLogRepository;
import gg.modl.backend.log.repository.CommandLogRepository;
import gg.modl.backend.log.repository.ImportedLogRepository;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.player.repository.PlayerImportRepository;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.enforcement.ImportedPunishmentEnforcement;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.access.TicketAccessKeys;
import gg.modl.backend.ticket.media.TicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RefusedReplayFilesTest {
    private static final String KEPT = "replays/kept.modlreplay";
    private static final String REFUSED = "replays/refused.modlreplay";

    @TempDir
    Path directory;

    private final ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
    private final ReplayRepository replays = mock(ReplayRepository.class);
    private final TicketMediaRepository ticketMedia = mock(TicketMediaRepository.class);
    private final ImportedReplayFiles replayFiles = mock(ImportedReplayFiles.class);
    private final StorageDeletionService deletion = mock(StorageDeletionService.class);
    private final Server server = TestServers.server("Server", "owner@example.com");

    @Test
    void aRefusedReplayFileIsDeletedOnlyByTheUnitThatRecordsItsReplayAsRejected() throws Exception {
        AtomicBoolean deletedInItsUnit = new AtomicBoolean();
        doAnswer(call -> {
            deletedInItsUnit.set(unitOfWork.insideWrite());
            return null;
        }).when(deletion).deleteWithUnit(any(), any());
        when(replayFiles.check(any())).thenReturn(new ReplayFileVerdict.Kept(4));
        when(replayFiles.check(argThat(file -> file != null && file.localKey().endsWith(REFUSED)))).thenAnswer(call -> {
            verify(deletion, never()).deleteWithUnit(any(), any());
            return new ReplayFileVerdict.Refused("modl_instance/" + REFUSED);
        });

        importReplays();

        verify(deletion).deleteWithUnit(server, List.of("modl_instance/" + REFUSED));
        assertThat(deletedInItsUnit).isTrue();
        verify(replays).insert(argThat(replay -> replay.getId().equals("kept")));
        verify(replays, never()).insert(argThat(replay -> replay.getId().equals("refused")));
    }

    @Test
    void ticketsKeepOnlyTheReplaysThatWereStored() throws Exception {
        when(replayFiles.check(any())).thenReturn(new ReplayFileVerdict.Kept(4));
        when(ticketMedia.findMediaIds(eq(MediaKind.REPLAY), any(), anyInt())).thenReturn(List.of("kept", "not-exported", "refused"))
            .thenReturn(List.of());
        ReplayDocument kept = new ReplayDocument();
        kept.setId("kept");
        when(replays.findByIds(List.of("kept", "not-exported", "refused"))).thenReturn(List.of(kept));
        AtomicBoolean clearedInAUnit = new AtomicBoolean();
        when(ticketMedia.clear(MediaKind.REPLAY, Set.of("not-exported", "refused"))).thenAnswer(call -> {
            clearedInAUnit.set(unitOfWork.insideWrite());
            return 2L;
        });

        importReplays();

        assertThat(clearedInAUnit).isTrue();
        verify(ticketMedia).findMediaIds(MediaKind.REPLAY, "refused", InClauseChunks.CHUNK_SIZE);
    }

    private void importReplays() throws Exception {
        HostedArchiveFixture fixture = new HostedArchiveFixture().object(KEPT, "kept").object(REFUSED, "refused")
            .line("replays", replay("refused", REFUSED)).line("replays", replay("kept", KEPT));
        ArchiveIndex index = ImportTestContexts.index(fixture, directory.resolve("index"));
        ImportContext context = ImportTestContexts.context(index);
        RoleMapper roles = new RoleMapper(context, List.of(), Set.of(), Set.of());
        ImportPlan plan = new ImportPlan(context, new SettingsImportPlan(Optional.empty(), context.types(), Map.of(), null, Set.of(), Set.of()),
            roles, StaffPlan.of(index, context.ids(), "owner@example.com", roles));
        ImportJob job = ImportJob.started("aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11", ImportSource.UPLOAD, null, 1, null, ImportTestContexts.NOW)
            .withStatus(ImportStatus.APPLYING).withPhase(ImportPhase.REPLAYS);
        ImportChoices choices = new ImportChoices(Set.of(), false,
            new RetentionPlan(RetentionChoice.STANDARD, 30, 365, true, 10, false, 0, 0, 0, 0));
        RecordUnits units = new RecordUnits(unitOfWork, mock(ConstraintViolations.class), mock(ImportStates.class),
            Clock.fixed(ImportTestContexts.NOW, ZoneOffset.UTC));

        try (HostedArchive archive = HostedArchive.open(fixture.write(directory))) {
            replayStep().run(PhaseRun.builder().job(job).server(server).ownerEmail("owner@example.com").archive(archive).plan(plan)
                .choices(choices).units(units).files(mock(ImportArchiveFiles.class)).stopRequested(() -> false).build());
        }
    }

    private PhaseStep replayStep() {
        RecordSteps steps = new RecordSteps(mock(PlayerImportRepository.class), mock(ImportedPunishmentEnforcement.class),
            mock(PlayerRepository.class), mock(StoredPlayerIds.class), mock(TicketRepository.class), ticketMedia,
            mock(TicketAccessKeys.class), replays, replayFiles, deletion, mock(ChatLogRepository.class), mock(CommandLogRepository.class),
            mock(ImportedLogRepository.class), mock(LogIds.class), mock(HostedImportStateRepository.class));
        return steps.steps().stream().filter(step -> step.phase() == ImportPhase.REPLAYS).findFirst().orElseThrow();
    }

    private static String replay(String id, String file) {
        return "{\"_id\":\"" + id + "\",\"status\":\"COMPLETE\",\"storageKey\":\"" + HostedArchiveFixture.PREFIX + file + "\"}";
    }
}
