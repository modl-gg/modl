package gg.modl.backend.update.check;

import gg.modl.backend.update.state.InstanceState;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.version.ReleaseVersion;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OfferedRelease {
    private final ReleaseEnvelopes envelopes;

    public Optional<SignedRelease> newerThan(ReleaseVersion current, InstanceState state) {
        return newerThan(current, state, release -> true);
    }

    public Optional<SignedRelease> newerThan(ReleaseVersion current, InstanceState state, Predicate<SignedRelease> wanted) {
        Optional<SignedRelease> stable = envelopes.reverify(state.stable().envelope());
        Optional<SignedRelease> prerelease = state.includePrereleases()
            ? envelopes.reverify(state.prerelease().envelope())
            : Optional.empty();
        return highest(newer(current, stable, prerelease).filter(wanted));
    }

    static Optional<SignedRelease> highestNewer(ReleaseVersion current, Optional<SignedRelease> stable,
                                                Optional<SignedRelease> prerelease) {
        return highest(newer(current, stable, prerelease));
    }

    private static Stream<SignedRelease> newer(ReleaseVersion current, Optional<SignedRelease> stable, Optional<SignedRelease> prerelease) {
        return Stream.concat(stable.stream(), prerelease.stream()).filter(release -> release.version().isNewerThan(current));
    }

    private static Optional<SignedRelease> highest(Stream<SignedRelease> releases) {
        return releases.max((left, right) -> left.version().compareTo(right.version()));
    }
}
