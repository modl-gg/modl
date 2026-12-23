package gg.modl.backend.media.deletion;

import org.jspecify.annotations.Nullable;

public record StoredMedia(String id, @Nullable String storageKey) {
    public boolean hasStoredFile() {
        return storageKey != null && !storageKey.isBlank();
    }
}
