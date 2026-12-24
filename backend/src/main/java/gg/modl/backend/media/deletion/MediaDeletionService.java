package gg.modl.backend.media.deletion;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.hold.MediaHold;
import gg.modl.backend.media.share.MediaShareRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.service.TicketMediaDetached;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
public class MediaDeletionService {
    private final Map<MediaKind, MediaRecordStore> stores = new EnumMap<>(MediaKind.class);
    private final TicketMediaRepository ticketMedia;
    private final MediaShareRepository shares;
    private final List<MediaHold> holds;
    private final StorageDeletionService storageDeletionService;
    private final UnitOfWork unitOfWork;
    private final ApplicationEventPublisher events;

    public MediaDeletionService(List<MediaRecordStore> stores, TicketMediaRepository ticketMedia, MediaShareRepository shares,
                                List<MediaHold> holds, StorageDeletionService storageDeletionService, UnitOfWork unitOfWork,
                                ApplicationEventPublisher events) {
        stores.forEach(store -> this.stores.put(store.kind(), store));
        this.ticketMedia = ticketMedia;
        this.shares = shares;
        this.holds = holds;
        this.storageDeletionService = storageDeletionService;
        this.unitOfWork = unitOfWork;
        this.events = events;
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

    public long purgeRecords(Server server, MediaKind kind, List<String> mediaIds, Collection<String> deletedKeys) {
        Set<String> gone = Set.copyOf(deletedKeys);
        long removed = 0L;
        for (List<String> chunk : InClauseChunks.<String>of(mediaIds.stream().sorted().toList())) {
            removed += unitOfWork.write(() -> {
                List<StoredMedia> locked = store(kind).lockForDeletion(chunk);
                List<String> ids = locked.stream().map(StoredMedia::id).toList();
                detach(kind, ids);
                long deleted = store(kind).deleteByIds(ids);
                deleteFilesAfterCommit(server, locked, gone);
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
        detach(kind, releasedIds);
        long removed = store.deleteByIds(releasedIds);
        deleteFilesAfterCommit(server, released, Set.of());
        return removed;
    }

    private void deleteFilesAfterCommit(Server server, List<StoredMedia> media, Set<String> alreadyDeleted) {
        List<String> storageKeys = media.stream()
            .flatMap(stored -> stored.storageKeys().stream())
            .filter(key -> !alreadyDeleted.contains(key))
            .toList();
        if (!storageKeys.isEmpty()) {
            unitOfWork.afterCommit(() -> storageDeletionService.delete(server, storageKeys));
        }
    }

    private void detach(MediaKind kind, List<String> mediaIds) {
        Set<String> ticketIds = ticketMedia.ticketIdsByMediaId(kind, mediaIds).values().stream()
            .flatMap(Set::stream)
            .collect(Collectors.toSet());
        ticketMedia.clear(kind, mediaIds);
        shares.deleteFor(kind, mediaIds);
        if (!ticketIds.isEmpty()) {
            unitOfWork.afterCommit(() -> events.publishEvent(new TicketMediaDetached(kind, ticketIds)));
        }
    }
}
