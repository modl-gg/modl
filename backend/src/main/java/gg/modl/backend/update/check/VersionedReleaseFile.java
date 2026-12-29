package gg.modl.backend.update.check;

import gg.modl.backend.update.UpdateProperties;
import gg.modl.update.release.ReleaseLayout;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import org.jspecify.annotations.Nullable;

final class VersionedReleaseFile {
    private final ReleaseHttpClient http;
    private final ReleaseEnvelopes envelopes;
    private final ReleaseLayout layout;

    VersionedReleaseFile(ReleaseHttpClient http, ReleaseEnvelopes envelopes, UpdateProperties properties) {
        this.http = http;
        this.envelopes = envelopes;
        this.layout = properties.releases();
    }

    Fetched fetch(ReleaseVersion version) throws IOException {
        ReleaseResponse response = http.get(URI.create(layout.releaseFile(version)), null, SignedRelease.MAX_ENVELOPE_BYTES, false);
        if (response.status() != ReleaseResponse.OK) {
            return new Failed(response.isRateLimited() ? CheckOutcome.RATE_LIMITED : CheckOutcome.NETWORK_ERROR, response.status(),
                response.retryAfter());
        }
        try {
            SignedRelease release = envelopes.verify(response.body());
            return release.version().equals(version)
                ? new Verified(release)
                : new Unusable(CheckOutcome.INVALID_MANIFEST, "describes modl " + release.version());
        } catch (ReleaseVerificationException e) {
            return new Unusable(CheckOutcome.of(e.reason()), "does not verify: " + e.getMessage());
        }
    }

    sealed interface Fetched {
    }

    record Verified(SignedRelease release) implements Fetched {
    }

    record Failed(CheckOutcome outcome, int status, @Nullable Duration retryAfter) implements Fetched {
    }

    record Unusable(CheckOutcome outcome, String problem) implements Fetched {
    }
}
