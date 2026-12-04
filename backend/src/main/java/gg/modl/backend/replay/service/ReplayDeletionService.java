package gg.modl.backend.replay.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReplayDeletionService {
    private final ReplayRepository replayRepository;
    private final TicketRepository ticketRepository;
    private final List<ReplayHold> holds;
    private final StorageDeletionService storageDeletionService;
    private final UnitOfWork unitOfWork;

    public long deleteUnheld(Server server, List<String> replayIds) {
        if (replayIds.isEmpty()) {
            return 0L;
        }
        return unitOfWork.write(() -> deleteUnheldInUnit(server, replayIds));
    }

    private long deleteUnheldInUnit(Server server, List<String> replayIds) {
        List<ReplayDocument> locked = replayRepository.lockForDeletion(replayIds);
        Set<String> held = heldAmong(server, locked.stream().map(ReplayDocument::getId).toList());
        List<ReplayDocument> released = locked.stream().filter(replay -> !held.contains(replay.getId())).toList();
        if (released.isEmpty()) {
            return 0L;
        }
        List<String> releasedIds = released.stream().map(ReplayDocument::getId).toList();
        long removed = replayRepository.deleteByIds(releasedIds);
        ticketRepository.clearReplayReferences(releasedIds);
        List<String> storageKeys = released.stream()
            .map(ReplayDocument::getStorageKey)
            .filter(key -> key != null && !key.isBlank())
            .toList();
        if (!storageKeys.isEmpty()) {
            unitOfWork.afterCommit(() -> storageDeletionService.delete(server, storageKeys));
        }
        return removed;
    }

    private Set<String> heldAmong(Server server, List<String> replayIds) {
        Set<String> held = new HashSet<>();
        if (replayIds.isEmpty()) {
            return held;
        }
        for (ReplayHold hold : holds) {
            held.addAll(hold.heldReplayIds(server, replayIds));
        }
        return held;
    }
}
