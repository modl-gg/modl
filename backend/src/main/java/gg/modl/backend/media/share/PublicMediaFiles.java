package gg.modl.backend.media.share;

import gg.modl.backend.database.unit.UnitFrame;
import gg.modl.backend.media.share.ShareableMedia.PublicFile;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.StorageMetadataService;
import java.io.ByteArrayInputStream;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PublicMediaFiles {
    private final ObjectStorage objectStorage;
    private final StorageLimitPolicy storageLimitPolicy;
    private final StorageMetadataService storageMetadataService;
    private final StorageDeletionService storageDeletionService;

    public PublicFile write(MediaCategory category, String fileName, String contentType, byte[] content, @Nullable String replacedKey) {
        String key = StorageKeyUtils.buildKey(category, fileName, null);
        storageLimitPolicy.reserve(key, content.length, storageLimitPolicy.uploadDeadline());
        try {
            objectStorage.write(key, new ByteArrayInputStream(content), content.length, contentType);
        } catch (RuntimeException e) {
            storageLimitPolicy.cancel(key);
            throw e;
        }
        return PublicFile.written(key, content.length, replacedKey);
    }

    public boolean record(Server server, PublicFile file, String contentType) {
        UnitFrame.requireWrite();
        if (!storageMetadataService.confirmUpload(server, file.storageKey(), file.size(), contentType).recorded()) {
            return false;
        }
        String replacedKey = file.replacedKey();
        if (replacedKey != null) {
            storageDeletionService.deleteWithUnit(server, List.of(replacedKey));
        }
        return true;
    }
}
