package gg.modl.backend.retention;

import org.jspecify.annotations.Nullable;

@FunctionalInterface
public interface CursorStep<K> {
    CursorBatch<K> delete(@Nullable K after, int limit);
}
