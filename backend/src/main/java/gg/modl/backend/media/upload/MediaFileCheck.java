package gg.modl.backend.media.upload;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

public sealed interface MediaFileCheck<V> {
    static <V> MediaFileCheck<V> valid(V value) {
        return new Valid<>(value);
    }

    static <V> MediaFileCheck<V> rewritten(V value, byte[] file) {
        return new Rewritten<>(value, file);
    }

    static <V> MediaFileCheck<V> invalid(String problem) {
        return new Refused<>(Refusal.FILE_INVALID, problem);
    }

    static <V> MediaFileCheck<V> targetExempt() {
        return new Refused<>(Refusal.TARGET_EXEMPT, "the target is exempt from capture");
    }

    record Valid<V>(V value) implements MediaFileCheck<V> {
    }

    final class Rewritten<V> implements MediaFileCheck<V> {
        private final V value;
        private final byte[] file;

        private Rewritten(V value, byte[] file) {
            this.value = value;
            this.file = file.clone();
        }

        public V value() {
            return value;
        }

        public long size() {
            return file.length;
        }

        public InputStream open() {
            return new ByteArrayInputStream(file);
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
