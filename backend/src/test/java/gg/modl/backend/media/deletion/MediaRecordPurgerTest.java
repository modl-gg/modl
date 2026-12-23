package gg.modl.backend.media.deletion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.share.MediaShareRepository;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.replay.service.ReplayRecords;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.ObjectProvider;
import org.junit.jupiter.api.Test;

class MediaRecordPurgerTest {
    private static final String R1_KEY = StorageNamespace.KEY_PREFIX + "replays/r1.modlreplay";
    private static final String EVIDENCE_KEY = StorageNamespace.KEY_PREFIX + "evidence/e1.png";

    private ReplayRepository replayRepository;
    private TicketRepository ticketRepository;
    private TicketMediaRepository ticketMedia;
    private StorageDeletionService storageDeletion;
    private MediaDeletionService deletion;
    private MediaRecordPurger purger;
    private ImmediateUnitOfWork unitOfWork;
    private Server server;

    @BeforeEach
    void setUp() {
        replayRepository = mock(ReplayRepository.class);
        ticketRepository = mock(TicketRepository.class);
        ticketMedia = mock(TicketMediaRepository.class);
        MediaShareRepository shares = mock(MediaShareRepository.class);
        when(shares.deleteFor(any(), anyList())).thenReturn(0L);
        unitOfWork = new ImmediateUnitOfWork();
        storageDeletion = mock(StorageDeletionService.class);
        deletion = new MediaDeletionService(List.of(new ReplayRecords(replayRepository, ticketRepository)), ticketMedia, shares,
            List.of(), storageDeletion, unitOfWork);
        ObjectProvider<MediaDeletionService> provider = mock();
        when(provider.getObject()).thenReturn(deletion);
        purger = new MediaRecordPurger(provider);
        server = TestServers.server("server", "admin@example.com");
    }

    @Test
    void deletedReplayFilesPurgeTheirRecordsAndTicketReferences() {
        when(replayRepository.findByStorageKeys(List.of(R1_KEY))).thenReturn(List.of(replay("r1", R1_KEY)));
        when(replayRepository.lockForDeletion(List.of("r1"))).thenReturn(List.of(replay("r1", R1_KEY)));
        when(replayRepository.deleteByIds(List.of("r1"))).thenReturn(1L);

        purger.onStoredObjectsDeleted(server, List.of(R1_KEY, EVIDENCE_KEY));

        verify(replayRepository).findByStorageKeys(List.of(R1_KEY));
        verify(replayRepository).deleteByIds(List.of("r1"));
        verify(ticketRepository).clearReplayReferences(List.of("r1"));
        verify(ticketMedia).clear(MediaKind.REPLAY, List.of("r1"));
        verify(storageDeletion, never()).delete(any(), anyList());
    }

    @Test
    void aDeletedReplayInTheSingularReplayFolderPurgesItsRecord() {
        String key = StorageNamespace.KEY_PREFIX + "replay/R-2/r2.modlreplay";
        when(replayRepository.findByStorageKeys(List.of(key))).thenReturn(List.of(replay("r2", key)));
        when(replayRepository.lockForDeletion(List.of("r2"))).thenReturn(List.of(replay("r2", key)));
        when(replayRepository.deleteByIds(List.of("r2"))).thenReturn(1L);

        purger.onStoredObjectsDeleted(server, List.of(key));

        verify(replayRepository).deleteByIds(List.of("r2"));
    }

    @Test
    void aDeletedFileWithAReplaysSegmentDeeperInItsKeyIsNotAReplay() {
        purger.onStoredObjectsDeleted(server, List.of(StorageNamespace.KEY_PREFIX + "article/replays/guide.png"));

        verify(replayRepository, never()).findByStorageKeys(any());
    }

    @Test
    void deletedNonReplayFilesAreIgnored() {
        purger.onStoredObjectsDeleted(server, List.of(EVIDENCE_KEY));

        verify(replayRepository, never()).findByStorageKeys(any());
        verify(replayRepository, never()).deleteByIds(any());
    }

    @Test
    void deletedReplayFilesWithoutRecordsChangeNothing() {
        when(replayRepository.findByStorageKeys(anyList())).thenReturn(List.of());

        purger.onStoredObjectsDeleted(server, List.of(R1_KEY));

        verify(replayRepository, never()).deleteByIds(any());
        verify(ticketRepository, never()).clearReplayReferences(any());
    }

    @Test
    void purgeReturnsTheNumberOfRemovedRecords() {
        when(replayRepository.lockForDeletion(List.of("r1"))).thenReturn(List.of(replay("r1", R1_KEY)));
        when(replayRepository.deleteByIds(List.of("r1"))).thenReturn(1L);

        assertEquals(1L, deletion.purgeRecords(server, MediaKind.REPLAY, List.of("r1"), List.of(R1_KEY)));
        assertEquals(0L, deletion.purgeRecords(server, MediaKind.REPLAY, List.of(), List.of()));
    }

    @Test
    void recordsAndTicketReferencesChangeInOneUnitPerFiveHundredReplays() {
        List<String> ids = IntStream.range(0, 501).mapToObj(index -> "r" + index).toList();

        deletion.purgeRecords(server, MediaKind.REPLAY, ids, List.of());

        assertEquals(2, unitOfWork.writes());
    }

    private ReplayDocument replay(String id, String storageKey) {
        ReplayDocument replay = new ReplayDocument();
        replay.setId(id);
        replay.setStorageKey(storageKey);
        replay.setStatus(ReplayDocument.STATUS_PENDING);
        return replay;
    }
}
