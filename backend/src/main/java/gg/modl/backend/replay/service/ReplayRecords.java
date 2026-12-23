package gg.modl.backend.replay.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.deletion.MediaRecordStore;
import gg.modl.backend.media.deletion.StoredMedia;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReplayRecords implements MediaRecordStore {
    private final ReplayRepository replays;
    private final TicketRepository tickets;

    @Override
    public MediaKind kind() {
        return MediaKind.REPLAY;
    }

    @Override
    public MediaCategory category() {
        return MediaCategory.REPLAY;
    }

    @Override
    public List<StoredMedia> lockForDeletion(Collection<String> mediaIds) {
        return replays.lockForDeletion(mediaIds).stream().map(replay -> new StoredMedia(replay.getId(), replay.getStorageKey())).toList();
    }

    @Override
    public long deleteByIds(Collection<String> mediaIds) {
        return replays.deleteByIds(mediaIds);
    }

    @Override
    public List<String> idsByStorageKeys(Collection<String> storageKeys) {
        return replays.findByStorageKeys(storageKeys).stream().map(ReplayDocument::getId).toList();
    }

    @Override
    public void detachFromTickets(Collection<String> mediaIds) {
        tickets.clearReplayReferences(mediaIds);
    }
}
