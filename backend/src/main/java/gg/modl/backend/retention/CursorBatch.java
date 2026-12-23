package gg.modl.backend.retention;

import java.util.Optional;

public interface CursorBatch<K> {
    long deleted();

    Optional<K> next();
}
