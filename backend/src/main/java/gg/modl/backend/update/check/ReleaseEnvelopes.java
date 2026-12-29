package gg.modl.backend.update.check;

import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.ReleaseTrust;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class ReleaseEnvelopes {
    private final ReleaseTrust trust;

    public SignedRelease verify(byte[] envelope) throws ReleaseVerificationException, IOException {
        return trust.verify(envelope);
    }

    public Optional<SignedRelease> reverify(@Nullable String storedEnvelope) {
        if (storedEnvelope == null || !hasKeys()) {
            return Optional.empty();
        }
        try {
            return Optional.of(verify(storedEnvelope.getBytes(StandardCharsets.UTF_8)));
        } catch (ReleaseVerificationException e) {
            log.warn("Ignored a stored release that no longer verifies: {}", e.getMessage());
            return Optional.empty();
        } catch (IOException e) {
            log.warn("Ignored a stored release, because the release key state could not be read: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public boolean hasKeys() {
        try {
            return trust.offersUpdates();
        } catch (IOException e) {
            log.warn("The release key state could not be read: {}", e.getMessage());
            return false;
        }
    }

    public static String text(byte[] envelope) {
        return new String(envelope, StandardCharsets.UTF_8);
    }
}
