package gg.modl.backend.transcription.protocol;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.infrastructure.util.Caches;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionResponseShape;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionShapeMemory {
    private static final int CAPACITY = 256;
    private static final Duration LIFETIME = Duration.ofHours(1);

    private final Cache<String, TranscriptionResponseShape> accepted = Caches.newBuilder()
        .maximumSize(CAPACITY)
        .expireAfterWrite(LIFETIME)
        .build();

    public TranscriptionResponseShape shapeFor(TranscriptionConnection connection) {
        TranscriptionResponseShape remembered = accepted.getIfPresent(connection.fingerprint());
        return remembered == null ? connection.provider().responseShape() : remembered;
    }

    public void remember(TranscriptionConnection connection, TranscriptionResponseShape shape) {
        accepted.put(connection.fingerprint(), shape);
    }
}
