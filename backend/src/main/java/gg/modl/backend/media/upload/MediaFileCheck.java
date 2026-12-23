package gg.modl.backend.media.upload;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class MediaFileCheck<V> {
    private final @Nullable Refusal refusal;
    private final @Nullable String problem;
    private final @Nullable V value;

    private MediaFileCheck(@Nullable Refusal refusal, @Nullable String problem, @Nullable V value) {
        this.refusal = refusal;
        this.problem = problem;
        this.value = value;
    }

    public static <V> MediaFileCheck<V> invalid(String problem) {
        return new MediaFileCheck<>(Refusal.FILE_INVALID, problem, null);
    }

    public static <V> MediaFileCheck<V> targetExempt() {
        return new MediaFileCheck<>(Refusal.TARGET_EXEMPT, "the target is exempt from capture", null);
    }

    public static <V> MediaFileCheck<V> valid(V value) {
        return new MediaFileCheck<>(null, null, value);
    }

    public Optional<Refusal> refusal() {
        return Optional.ofNullable(refusal);
    }

    public Optional<String> problem() {
        return Optional.ofNullable(problem);
    }

    public Optional<V> value() {
        return Optional.ofNullable(value);
    }

    public enum Refusal {
        FILE_INVALID(MediaConfirmation.FILE_INVALID),
        TARGET_EXEMPT(MediaConfirmation.TARGET_EXEMPT);

        private final MediaConfirmation outcome;

        Refusal(MediaConfirmation outcome) {
            this.outcome = outcome;
        }

        public MediaConfirmation outcome() {
            return outcome;
        }
    }
}
