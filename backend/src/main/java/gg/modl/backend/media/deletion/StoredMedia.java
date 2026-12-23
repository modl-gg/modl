package gg.modl.backend.media.deletion;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record StoredMedia(String id, List<String> storageKeys) {
    public StoredMedia {
        storageKeys = List.copyOf(storageKeys);
    }

    public static StoredMedia of(String id, @Nullable String... storageKeys) {
        return new StoredMedia(id, Arrays.stream(storageKeys)
            .filter(Objects::nonNull)
            .filter(key -> !key.isBlank())
            .toList());
    }
}
