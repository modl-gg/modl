package gg.modl.backend.ai.capability;

import java.time.Instant;
import java.util.Optional;

public record EndpointVerification(String fingerprint, long verifiedAt) {
    public Optional<Instant> verifiedFor(Optional<String> effectiveFingerprint) {
        return effectiveFingerprint.filter(fingerprint::equals).map(ignored -> Instant.ofEpochMilli(verifiedAt));
    }
}
