package gg.modl.backend.media.deletion;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StoredObjectDeletionListener;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class MediaRecordPurger implements StoredObjectDeletionListener {
    private final ObjectProvider<MediaDeletionService> deletions;

    @Override
    public void onStoredObjectsDeleted(Server server, Collection<String> keys) {
        MediaDeletionService deletion = deletions.getObject();
        Map<MediaKind, List<String>> keysByKind = new EnumMap<>(MediaKind.class);
        keys.stream()
            .filter(key -> key != null && !key.isBlank())
            .forEach(key -> deletion.kindOwning(key).ifPresent(kind -> keysByKind.computeIfAbsent(kind, ignored -> new ArrayList<>()).add(key)));
        keysByKind.forEach((kind, kindKeys) -> purge(deletion, server, kind, kindKeys));
    }

    private static void purge(MediaDeletionService deletion, Server server, MediaKind kind, List<String> storageKeys) {
        List<String> mediaIds = deletion.store(kind).idsByStorageKeys(storageKeys).stream().distinct().collect(Collectors.toList());
        long removed = deletion.purgeRecords(server, kind, mediaIds, storageKeys);
        if (removed > 0) {
            log.info("Removed {} {} record(s) whose stored file was deleted", removed, kind.id().toLowerCase(Locale.ROOT));
        }
    }
}
