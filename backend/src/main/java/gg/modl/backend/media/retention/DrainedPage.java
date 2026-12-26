package gg.modl.backend.media.retention;

import gg.modl.backend.retention.CursorBatch;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

public record DrainedPage<K>(long deleted, Optional<K> next) implements CursorBatch<K> {
    public static <T, K> DrainedPage<K> of(List<T> page, int size, Function<T, K> cursor, long deleted) {
        return new DrainedPage<>(deleted, page.size() < size ? Optional.empty() : Optional.of(cursor.apply(page.getLast())));
    }
}
