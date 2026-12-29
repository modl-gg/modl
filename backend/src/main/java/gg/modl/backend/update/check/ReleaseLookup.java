package gg.modl.backend.update.check;

import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.check.VersionedReleaseFile.Failed;
import gg.modl.backend.update.check.VersionedReleaseFile.Unusable;
import gg.modl.backend.update.check.VersionedReleaseFile.Verified;
import gg.modl.backend.update.state.ReleaseChannelState;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.time.Clock;
import java.util.Optional;

public final class ReleaseLookup {
    private final ReleaseHttpClient http;
    private final StableReleaseSource stable;
    private final PrereleaseSource prerelease;
    private final VersionedReleaseFile releaseFile;

    public ReleaseLookup(UpdateProperties properties, ReleaseBuild build, ReleaseTrust trust, Clock clock) {
        this.http = new ReleaseHttpClient(properties, build, clock);
        ReleaseEnvelopes envelopes = new ReleaseEnvelopes(trust);
        this.stable = new StableReleaseSource(http, envelopes, properties);
        this.prerelease = new PrereleaseSource(http, envelopes, properties);
        this.releaseFile = new VersionedReleaseFile(http, envelopes, properties);
    }

    public Optional<SignedRelease> newest(ReleaseVersion current, boolean includePrereleases) throws IOException {
        SourceResult stableResult = stable.fetch(ReleaseChannelState.EMPTY);
        requireAnswered(stableResult);
        Optional<SignedRelease> prereleaseRelease = Optional.empty();
        if (includePrereleases) {
            SourceResult prereleaseResult = prerelease.fetch(ReleaseChannelState.EMPTY);
            requireAnswered(prereleaseResult);
            prereleaseRelease = prereleaseResult.release();
        }
        return OfferedRelease.highestNewer(current, stableResult.release(), prereleaseRelease);
    }

    public SignedRelease exact(ReleaseVersion version) throws IOException {
        return switch (releaseFile.fetch(version)) {
            case Verified verified -> verified.release();
            case Failed failed -> throw new IOException(describe(version, failed));
            case Unusable unusable -> throw new IOException("The release file of modl " + version + " " + unusable.problem());
        };
    }

    private static String describe(ReleaseVersion version, Failed failed) {
        if (failed.outcome() == CheckOutcome.RATE_LIMITED) {
            return "GitHub limits requests, try again later";
        }
        return failed.status() == ReleaseResponse.NOT_FOUND
            ? "modl " + version + " was not found"
            : "The release file of modl " + version + " could not be downloaded (HTTP " + failed.status() + ")";
    }

    public ReleaseHttpClient http() {
        return http;
    }

    private static void requireAnswered(SourceResult result) throws IOException {
        if (result.outcome().isFailure()) {
            throw new IOException("The release check failed (" + result.outcome() + ")");
        }
    }
}
