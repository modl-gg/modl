package gg.modl.backend.media.deletion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.failure.DatabaseUnavailableException.Reason;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.hold.MediaHold;
import gg.modl.backend.media.share.MediaShareRepository;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.replay.service.ReplayRecords;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.media.TicketMediaRepository;
import gg.modl.backend.ticket.media.TicketMediaDetached;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

class MediaDeletionServiceTest {
    private static final String R1_KEY = StorageNamespace.KEY_PREFIX + "replays/r1.modlreplay";
    private static final String R2_KEY = StorageNamespace.KEY_PREFIX + "replays/r2.modlreplay";

    private final Server server = TestServers.server("server", "admin@example.com");
    private final List<String> heldInsideTheUnit = new ArrayList<>();
    private ReplayRepository replayRepository;
    private TicketMediaRepository ticketMedia;
    private MediaShareRepository shares;
    private StorageDeletionService storageDeletionService;
    private ImmediateUnitOfWork unitOfWork;
    private ApplicationEventPublisher events;
    private MediaDeletionService service;

    @BeforeEach
    void setUp() {
        replayRepository = mock(ReplayRepository.class);
        ticketMedia = mock(TicketMediaRepository.class);
        shares = mock(MediaShareRepository.class);
        when(shares.deleteFor(any(), anyList())).thenReturn(0L);
        storageDeletionService = mock(StorageDeletionService.class);
        unitOfWork = new ImmediateUnitOfWork();
        events = mock(ApplicationEventPublisher.class);
        MediaHold lateHold = (target, kind, ids) -> {
            assertTrue(unitOfWork.insideWrite());
            Set<String> held = Set.copyOf(heldInsideTheUnit);
            return ids.stream().filter(held::contains).collect(Collectors.toSet());
        };
        service = new MediaDeletionService(List.of(new ReplayRecords(replayRepository)), ticketMedia, shares,
            List.of(lateHold), storageDeletionService, unitOfWork, events);
    }

    @Test
    void releasedReplaysAndTheRecordsOfTheirFilesAreDeletedInOneUnit() {
        when(replayRepository.lockForDeletion(List.of("r1", "r2"))).thenReturn(List.of(replay("r1", R1_KEY), replay("r2", R2_KEY)));
        when(replayRepository.deleteByIds(List.of("r1", "r2"))).thenReturn(2L);
        doAnswer(invocation -> {
            assertTrue(unitOfWork.insideWrite());
            return null;
        }).when(storageDeletionService).deleteWithUnit(any(), anyCollection());

        long deleted = service.deleteUnheld(server, MediaKind.REPLAY, List.of("r1", "r2"));

        assertEquals(2L, deleted);
        InOrder order = inOrder(replayRepository, ticketMedia, shares, storageDeletionService);
        order.verify(replayRepository).lockForDeletion(List.of("r1", "r2"));
        order.verify(ticketMedia).clear(MediaKind.REPLAY, List.of("r1", "r2"));
        order.verify(shares).deleteFor(MediaKind.REPLAY, List.of("r1", "r2"));
        order.verify(replayRepository).deleteByIds(List.of("r1", "r2"));
        order.verify(storageDeletionService).deleteWithUnit(server, List.of(R1_KEY, R2_KEY));
    }

    @Test
    void aHoldThatAppearsAfterThePageWasReadKeepsTheReplayAndItsObject() {
        when(replayRepository.lockForDeletion(List.of("r1", "r2"))).thenAnswer(invocation -> {
            heldInsideTheUnit.add("r2");
            return List.of(replay("r1", R1_KEY), replay("r2", R2_KEY));
        });
        when(replayRepository.deleteByIds(List.of("r1"))).thenReturn(1L);

        assertEquals(1L, service.deleteUnheld(server, MediaKind.REPLAY, List.of("r1", "r2")));

        verify(replayRepository).deleteByIds(List.of("r1"));
        verify(ticketMedia).clear(MediaKind.REPLAY, List.of("r1"));
        verify(storageDeletionService).deleteWithUnit(server, List.of(R1_KEY));
    }

    @Test
    void anExplicitDeleteIgnoresHolds() {
        heldInsideTheUnit.add("r1");
        when(replayRepository.lockForDeletion(List.of("r1"))).thenReturn(List.of(replay("r1", R1_KEY)));
        when(replayRepository.deleteByIds(List.of("r1"))).thenReturn(1L);

        assertEquals(1L, service.delete(server, MediaKind.REPLAY, List.of("r1")));
    }

    @Test
    void theTicketsThatLoseMediaAreAnnouncedOnceAfterCommit() {
        when(replayRepository.lockForDeletion(List.of("r1", "r2"))).thenReturn(List.of(replay("r1", R1_KEY), replay("r2", R2_KEY)));
        when(ticketMedia.ticketIdsByMediaId(MediaKind.REPLAY, List.of("r1", "r2")))
            .thenReturn(Map.of("r1", Set.of("ticket-a", "ticket-b"), "r2", Set.of("ticket-b")));
        when(replayRepository.deleteByIds(List.of("r1", "r2"))).thenReturn(2L);
        doAnswer(invocation -> {
            assertFalse(unitOfWork.insideWrite());
            return null;
        }).when(events).publishEvent(any(Object.class));

        service.delete(server, MediaKind.REPLAY, List.of("r1", "r2"));

        InOrder order = inOrder(ticketMedia, events);
        order.verify(ticketMedia).ticketIdsByMediaId(MediaKind.REPLAY, List.of("r1", "r2"));
        order.verify(ticketMedia).clear(MediaKind.REPLAY, List.of("r1", "r2"));
        order.verify(events).publishEvent(new TicketMediaDetached(MediaKind.REPLAY, Set.of("ticket-a", "ticket-b")));
    }

    @Test
    void noObjectIsDeletedWhenTheUnitFails() {
        when(replayRepository.lockForDeletion(List.of("r1"))).thenReturn(List.of(replay("r1", R1_KEY)));
        when(replayRepository.deleteByIds(List.of("r1"))).thenThrow(new DatabaseUnavailableException(Reason.SHUTTING_DOWN));

        assertThrows(DatabaseUnavailableException.class, () -> service.deleteUnheld(server, MediaKind.REPLAY, List.of("r1")));

        verifyNoInteractions(storageDeletionService);
    }

    @Test
    void blankAndMissingStorageKeysOnlyPurgeTheRecord() {
        when(replayRepository.lockForDeletion(List.of("r1", "r2"))).thenReturn(List.of(replay("r1", "  "), replay("r2", null)));
        when(replayRepository.deleteByIds(List.of("r1", "r2"))).thenReturn(2L);

        assertEquals(2L, service.deleteUnheld(server, MediaKind.REPLAY, List.of("r1", "r2")));

        verify(replayRepository).deleteByIds(List.of("r1", "r2"));
        verifyNoInteractions(storageDeletionService);
    }

    @Test
    void replaysThatAreAlreadyGoneAreSkipped() {
        when(replayRepository.lockForDeletion(List.of("gone"))).thenReturn(List.of());

        assertEquals(0L, service.deleteUnheld(server, MediaKind.REPLAY, List.of("gone")));

        verify(replayRepository, never()).deleteByIds(anyCollection());
        verifyNoInteractions(storageDeletionService);
    }

    @Test
    void anEmptyBatchDoesNothing() {
        assertEquals(0L, service.deleteUnheld(server, MediaKind.REPLAY, List.of()));

        verifyNoInteractions(storageDeletionService, replayRepository);
    }

    private static ReplayDocument replay(String id, String storageKey) {
        ReplayDocument replay = new ReplayDocument();
        replay.setId(id);
        replay.setStorageKey(storageKey);
        replay.setStatus(MediaStatus.COMPLETE);
        return replay;
    }
}
