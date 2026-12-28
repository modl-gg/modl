package gg.modl.backend.update.rollout;

import gg.modl.backend.update.state.StoredRollout;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
import java.time.Instant;

record ServerRollout(SignedRelease release, StoredRollout stored) {
    ReleaseVersion version() {
        return release.version();
    }

    Instant startedAt() {
        return stored.startedAt();
    }

    boolean restarting() {
        return stored.restarting();
    }

    boolean continued() {
        return stored.continued();
    }
}
