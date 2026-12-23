package gg.modl.backend.media.deletion;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.storage.MediaCategory;
import java.util.Collection;
import java.util.List;

public interface MediaRecordStore {
    MediaKind kind();

    MediaCategory category();

    List<StoredMedia> lockForDeletion(Collection<String> mediaIds);

    long deleteByIds(Collection<String> mediaIds);

    List<String> idsByStorageKeys(Collection<String> storageKeys);

    default void detachFromTickets(Collection<String> mediaIds) {
    }
}
