package gg.modl.backend.update.state;

import java.time.Instant;
import java.util.Optional;

public interface InstanceStateRepository {
    Optional<InstanceState> find();

    void scheduleNextCheck(Instant nextCheckAt);

    void recordCheck(CheckRecord check);

    void updateSettings(boolean checksEnabled, boolean includePrereleases, boolean automaticPatches);

    boolean markNotified(String version);

    void dismiss(String version, String email);

    boolean confirmRunningVersion(String version, Instant at);

    void startRollout(String version, String envelope, Instant startedAt);

    boolean moveRolloutToRestarting(String version, Instant startedAt);

    boolean continueRollout(String version, Instant startedAt);

    boolean endRollout(String version, Instant startedAt);

    void raiseServerUpdateAttempt(Instant at);
}
