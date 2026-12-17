package gg.modl.backend.storage;

import gg.modl.backend.storage.service.StorageKeyUtils;

public final class StorageFolders {
    public static final String REPLAYS = "replays";

    private StorageFolders() {
    }

    public static boolean servedByStorageUrl(String key) {
        return key.startsWith(StorageNamespace.KEY_PREFIX)
            && StorageKeySegments.isCanonical(key)
            && !StorageKeyUtils.belongsTo(key, MediaCategory.REPLAY);
    }
}
