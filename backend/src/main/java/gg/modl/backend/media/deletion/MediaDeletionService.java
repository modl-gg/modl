package gg.modl.backend.media.deletion;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.hold.MediaHold;
import gg.modl.backend.media.share.MediaShareRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class MediaDeletionService {
    private final Map<MediaKind, MediaRecordStore> stores = new EnumMap<>(MediaKind.class);
    private final TicketMediaRepository ticketMedia;
    private final MediaShareRepository shares;
    private final List<MediaHold> holds;
    private final StorageDeletionService storageDeletionService;
    private final UnitOfWork unitOfWork;

    public MediaDeletionService(List<MediaRecordStore> stores, TicketMediaRepository ticketMedia, MediaShareRepository shares,
                                List<MediaHold> holds, StorageDeletionService storageDeletionService, UnitOfWork unitOfWork) {
        stores.forEach(store -> this.stores.put(store.kind(), store));
        this.ticketMedia = ticketMedia;
        this.shares = shares;
        this.holds = holds;
        this.storageDeletionService = storageDeletionService;
        this.unitOfWork = unitOfWork;
    }

    public long deleteUnheld(Server server, MediaKind kind, List<String> mediaIds) {
        if (mediaIds.isEmpty()) {
            return 0L;
        }
        return unitOfWork.write(() -> deleteInUnit(server, kind, mediaIds, true));
    }

    public long delete(Server server, MediaKind kind, List<String> mediaIds) {
        if (mediaIds.isEmpty()) {
            return 0L;
        }
        return unitOfWork.write(() -> deleteInUnit(server, kind, mediaIds, false));
    }

    public Set<String> heldAmong(Server server, MediaKind kind, List<String> mediaIds) {
        Set<String> held = new HashSet<>();
        if (mediaIds.isEmpty()) {
            return held;
        }
        for (MediaHold hold : holds) {
            held.addAll(hold.held(server, kind, mediaIds));
        }
        return held;
    }

    public long purgeRecords(Server server, MediaKind kind, List<String> mediaIds) {
        long removed = 0L;
        for (List<String> chunk : InClauseChunks.<String>of(mediaIds.stream().sorted().toList())) {
            removed += unitOfWork.write(() -> {
                long deleted = store(kind).deleteByIds(chunk);
                List<String> derived = detach(kind, chunk);
                if (!derived.isEmpty()) {
                    unitOfWork.afterCommit(() -> storageDeletionService.delete(server, derived));
                }
                return deleted;
            });
        }
        return removed;
    }

    public Optional<MediaKind> kindOwning(String storageKey) {
        return stores.values().stream()
            .filter(store -> StorageKeyUtils.belongsTo(storageKey, store.category()))
            .map(MediaRecordStore::kind)
            .findFirst();
    }

    public MediaRecordStore store(MediaKind kind) {
        MediaRecordStore store = stores.get(kind);
        if (store == null) {
            throw new IllegalStateException("No media records for " + kind);
        }
        return store;
    }

    private long deleteInUnit(Server server, MediaKind kind, List<String> mediaIds, boolean respectHolds) {
        MediaRecordStore store = store(kind);
        List<StoredMedia> locked = store.lockForDeletion(mediaIds);
        Set<String> held = respectHolds ? heldAmong(server, kind, locked.stream().map(StoredMedia::id).toList()) : Set.of();
        List<StoredMedia> released = locked.stream().filter(media -> !held.contains(media.id())).toList();
        if (released.isEmpty()) {
            return 0L;
        }
        List<String> releasedIds = released.stream().map(StoredMedia::id).toList();
        long removed = store.deleteByIds(releasedIds);
        List<String> storageKeys = new ArrayList<>(detach(kind, releasedIds));
        released.stream().filter(StoredMedia::hasStoredFile).map(StoredMedia::storageKey).forEach(storageKeys::add);
        if (!storageKeys.isEmpty()) {
            unitOfWork.afterCommit(() -> storageDeletionService.delete(server, storageKeys));
        }
        return removed;
    }

    private List<String> detach(MediaKind kind, List<String> mediaIds) {
        ticketMedia.clear(kind, mediaIds);
        store(kind).detachFromTickets(mediaIds);
        return shares.deleteFor(kind, mediaIds);
    }
}
