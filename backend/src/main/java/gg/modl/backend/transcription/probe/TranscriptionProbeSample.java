package gg.modl.backend.transcription.probe;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionProbeSample {
    static final String RESOURCE = "/gg/modl/backend/transcription/transcription-probe.opus";
    static final long MAX_BYTES = 256 * 1024;

    private final byte[] bytes = load();

    public byte[] bytes() {
        return bytes.clone();
    }

    private static byte[] load() {
        try (InputStream input = TranscriptionProbeSample.class.getResourceAsStream(RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("The transcription probe sample is missing");
            }
            byte[] read = input.readNBytes((int) MAX_BYTES + 1);
            if (read.length > MAX_BYTES) {
                throw new IllegalStateException("The transcription probe sample is too large");
            }
            return read;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
