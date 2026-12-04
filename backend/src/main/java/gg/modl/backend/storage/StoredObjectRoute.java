package gg.modl.backend.storage;

import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import java.net.URI;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class StoredObjectRoute {
    public static final String PREFIX = RESTMappingV1.STORAGE_OBJECTS + "/";

    private StoredObjectRoute() {
    }

    public static String of(String key) {
        return PREFIX + key;
    }

    public static Optional<String> keyOf(@Nullable String url) {
        if (url == null) {
            return Optional.empty();
        }
        try {
            URI uri = URI.create(url);
            String path = uri.getPath();
            if (uri.getScheme() != null || uri.getRawAuthority() != null || path == null || !path.startsWith(PREFIX)) {
                return Optional.empty();
            }
            String key = path.substring(PREFIX.length());
            return StorageKeySegments.isCanonical(key) ? Optional.of(key) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
