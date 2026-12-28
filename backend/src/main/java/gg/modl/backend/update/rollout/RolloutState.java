package gg.modl.backend.update.rollout;

import gg.modl.backend.update.state.StoredRollout;
import gg.modl.update.PluginUpdateTarget;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
import org.jspecify.annotations.Nullable;

record RolloutState(@Nullable StoredRollout stored, @Nullable SignedRelease release, long attempt) {
    static final RolloutState NONE = new RolloutState(null, null, 0);

    @Nullable ServerRollout rollout() {
        return stored == null || release == null ? null : new ServerRollout(release, stored);
    }

    boolean isUnverified() {
        return stored != null && release == null;
    }

    boolean isRestarting() {
        return stored != null && stored.restarting();
    }

    PluginUpdateTarget target(ReleaseVersion running) {
        return stored == null ? new PluginUpdateTarget(running, true, attempt)
            : new PluginUpdateTarget(ReleaseVersion.parse(stored.version()), stored.restarting(), attempt);
    }
}
