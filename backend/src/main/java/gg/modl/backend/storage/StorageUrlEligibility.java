package gg.modl.backend.storage;

import gg.modl.backend.storage.service.StorageKeyUtils;

public final class StorageUrlEligibility {
    private StorageUrlEligibility() {
    }

    public static boolean servedByStorageUrl(String key) {
        return key.startsWith(StorageNamespace.KEY_PREFIX)
            && StorageKeySegments.isCanonical(key)
            && StorageKeyUtils.categoryOf(key).filter(MediaCategory::staffOnly).isEmpty();
    }
}
