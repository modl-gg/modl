package gg.modl.backend.media.upload;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class MediaFileCheck<V> {
    private final @Nullable String problem;
    private final @Nullable V value;

    private MediaFileCheck(@Nullable String problem, @Nullable V value) {
        this.problem = problem;
        this.value = value;
    }

    public static <V> MediaFileCheck<V> invalid(String problem) {
        return new MediaFileCheck<>(problem, null);
    }

    public static <V> MediaFileCheck<V> valid(V value) {
        return new MediaFileCheck<>(null, value);
    }

    public Optional<String> problem() {
        return Optional.ofNullable(problem);
    }

    public Optional<V> value() {
        return Optional.ofNullable(value);
    }
}
