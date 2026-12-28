package gg.modl.backend.update.rollout;

import gg.modl.backend.update.state.CheckRecord;
import gg.modl.backend.update.state.InstanceState;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.backend.update.state.ReleaseChannelState;
import gg.modl.backend.update.state.StoredRollout;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

final class RememberedInstanceState implements InstanceStateRepository {
    private @Nullable StoredRollout rollout;
    private long attempt;
    private boolean automaticPatches;
    private boolean prereleases;
    private ReleaseChannelState stable = ReleaseChannelState.EMPTY;
    private ReleaseChannelState prerelease = ReleaseChannelState.EMPTY;
    private boolean failing;

    void fail(boolean fails) {
        failing = fails;
    }

    void offer(ReleaseChannelState newestStable, ReleaseChannelState newestPrerelease) {
        stable = newestStable;
        prerelease = newestPrerelease;
    }

    @Override
    public Optional<InstanceState> find() {
        return Optional.of(new InstanceState("3.0.0", Instant.EPOCH, true, prereleases, null, null, 0, null, stable, prerelease, null, null,
            null, rollout, attempt, automaticPatches));
    }

    @Override
    public void startRollout(String version, String envelope, Instant startedAt) {
        rollout = new StoredRollout(version, envelope, startedAt, false, false);
        attempt++;
    }

    @Override
    public boolean moveRolloutToRestarting(String version, Instant startedAt) {
        failWhenAsked();
        StoredRollout current = rollout;
        if (current == null || current.restarting() || !isRollout(current, version, startedAt)) {
            return false;
        }
        rollout = new StoredRollout(version, current.envelope(), startedAt, true, false);
        return true;
    }

    @Override
    public boolean continueRollout(String version, Instant startedAt) {
        failWhenAsked();
        StoredRollout current = rollout;
        if (current == null || current.continued() || !isRollout(current, version, startedAt)) {
            return false;
        }
        rollout = new StoredRollout(version, current.envelope(), startedAt, true, true);
        return true;
    }

    @Override
    public boolean endRollout(String version, Instant startedAt) {
        StoredRollout current = rollout;
        if (current == null || !isRollout(current, version, startedAt)) {
            return false;
        }
        rollout = null;
        return true;
    }

    @Override
    public void raiseServerUpdateAttempt(Instant at) {
        attempt++;
    }

    @Override
    public void updateSettings(boolean checksEnabled, boolean includePrereleases, boolean automatic) {
        prereleases = includePrereleases;
        automaticPatches = automatic;
    }

    @Override
    public void scheduleNextCheck(Instant nextCheckAt) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void recordCheck(CheckRecord check) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean markNotified(String version) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void dismiss(String version, String email) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean confirmRunningVersion(String version, Instant at) {
        throw new UnsupportedOperationException();
    }

    private void failWhenAsked() {
        if (failing) {
            throw new IllegalStateException("The database does not answer");
        }
    }

    private static boolean isRollout(StoredRollout current, String version, Instant startedAt) {
        return current.version().equals(version) && current.startedAt().equals(startedAt);
    }
}
