package gg.modl.backend.update.rollout;

import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.check.ReleaseEnvelopes;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.state.StoredRollout;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.FailedUpdate;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
class StoredRollouts {
    private final ReleaseEnvelopes envelopes;
    private final UpdateFiles files;
    private final ReleaseBuild build;
    private final DeploymentProfile deployment;
    private final AtomicBoolean unreadableFailureReported = new AtomicBoolean();

    Judged judge(StoredRollout stored) throws IOException {
        ReleaseVersion version = ReleaseVersion.tryParse(stored.version());
        if (version == null) {
            return Judged.over(RolloutEnd.RELEASE_REJECTED);
        }
        RolloutEnd end = endOf(version, stored);
        if (end != null) {
            return Judged.over(end);
        }
        try {
            SignedRelease release = envelopes.verify(stored.envelope().getBytes(StandardCharsets.UTF_8));
            return release.version().equals(version)
                ? new Judged(release, null)
                : Judged.over(RolloutEnd.RELEASE_REJECTED);
        } catch (ReleaseVerificationException rejected) {
            return Judged.over(RolloutEnd.RELEASE_REJECTED);
        }
    }

    private @Nullable RolloutEnd endOf(ReleaseVersion version, StoredRollout stored) {
        if (version.compatibleWith(build.version())) {
            return RolloutEnd.PANEL_RUNS_IT;
        }
        if (!version.isNewerThan(build.version())) {
            return RolloutEnd.NOT_NEWER;
        }
        if (deployment.updateKind().isEmpty()) {
            return RolloutEnd.NOT_POSSIBLE_HERE;
        }
        FailedUpdate failure = lastFailure();
        boolean failed = failure != null && failure.to().equals(version)
            && !failure.failedAt().isBefore(stored.startedAt().truncatedTo(ChronoUnit.MILLIS));
        return failed ? RolloutEnd.UPDATE_FAILED : null;
    }

    private @Nullable FailedUpdate lastFailure() {
        try {
            return files.readLastFailure();
        } catch (UpdateStateException e) {
            if (unreadableFailureReported.compareAndSet(false, true)) {
                log.warn("The last update failure could not be read, so the update of the Minecraft servers goes on without it: {}",
                    e.getMessage());
            }
            return null;
        }
    }

    record Judged(@Nullable SignedRelease release, @Nullable RolloutEnd end) {
        static final Judged NONE = new Judged(null, null);

        static Judged over(RolloutEnd end) {
            return new Judged(null, end);
        }
    }
}
