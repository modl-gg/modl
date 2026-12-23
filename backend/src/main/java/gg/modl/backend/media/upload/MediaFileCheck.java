package gg.modl.backend.media.upload;

import java.io.InputStream;
import java.util.function.Supplier;

public sealed interface MediaFileCheck<V> {
    static <V> MediaFileCheck<V> valid(V value) {
        return new Valid<>(value);
    }

    static <V> MediaFileCheck<V> rewritten(V value, long size, Supplier<InputStream> file) {
        return new Rewritten<>(value, size, file);
    }

    static <V> MediaFileCheck<V> invalid(String problem) {
        return new Refused<>(Refusal.FILE_INVALID, problem);
    }

    static <V> MediaFileCheck<V> targetExempt() {
        return new Refused<>(Refusal.TARGET_EXEMPT, "the target is exempt from capture");
    }

    record Valid<V>(V value) implements MediaFileCheck<V> {
    }

    record Rewritten<V>(V value, long size, Supplier<InputStream> file) implements MediaFileCheck<V> {
        public InputStream open() {
            return file.get();
        }
    }

    record Refused<V>(Refusal refusal, String problem) implements MediaFileCheck<V> {
    }

    enum Refusal {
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
