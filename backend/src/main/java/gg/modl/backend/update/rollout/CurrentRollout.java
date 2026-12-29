package gg.modl.backend.update.rollout;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.compat.PluginTargets;
import gg.modl.backend.update.install.UpdateAudit;
import gg.modl.backend.update.rollout.StoredRollouts.Judged;
import gg.modl.backend.update.state.InstanceState;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.backend.update.state.StoredRollout;
import gg.modl.proto.modl.v1.PanelResource;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
class CurrentRollout {
    static final Duration SETTLE_TIME = Duration.ofMinutes(2);

    private final InstanceStateRepository repository;
    private final UnitOfWork unitOfWork;
    private final StoredRollouts storedRollouts;
    private final RolloutLease lease;
    private final PluginTargets targets;
    private final UpdateAudit audit;
    private final RealtimeEventPublisher realtime;
    private final InstanceContext instance;
    private final ReleaseBuild build;
    private final Clock clock;
    private volatile RolloutState state = RolloutState.NONE;
    private volatile boolean outdated = true;
    private volatile @Nullable Instant committedAt;

    void committed() {
        committedAt = clock.instant();
        outdated = true;
    }

    boolean needsFollowing() {
        return committedAt != null && (outdated || state.rollout() != null);
    }

    boolean isSettled() {
        Instant committed = committedAt;
        return committed != null && !clock.instant().isBefore(committed.plus(SETTLE_TIME));
    }

    RolloutState state() {
        return state;
    }

    @Nullable ServerRollout rollout() {
        return state.rollout();
    }

    Optional<StoredRollout> stored() {
        return unitOfWork.read(repository::find).map(InstanceState::rollout);
    }

    void change(Runnable write) {
        outdated = true;
        unitOfWork.write(write);
        load();
    }

    void end(StoredRollout rollout, String description, @Nullable String requestedBy) {
        change(() -> endStored(rollout, description, requestedBy));
    }

    void endByItself(StoredRollout rollout, RolloutEnd end) {
        end(rollout, endedDescription(rollout, end), null);
    }

    void loadWhenOutdated() {
        if (outdated) {
            load();
        }
    }

    void load() {
        InstanceState stored = unitOfWork.read(repository::find).orElse(null);
        StoredRollout rollout = stored == null ? null : stored.rollout();
        long attempt = stored == null ? 0 : stored.serverUpdateAttempt();
        Judged judged;
        try {
            judged = rollout == null ? Judged.NONE : storedRollouts.judge(rollout);
        } catch (IOException e) {
            if (!state.isUnverified()) {
                log.warn("The update of the Minecraft servers waits, because its release could not be checked: {}", e.getMessage());
            }
            publish(new RolloutState(rollout, null, attempt));
            return;
        }
        publish(new RolloutState(judged.release() == null ? null : rollout, judged.release(), attempt));
        RolloutEnd end = judged.end();
        if (rollout != null && end != null) {
            if (committedAt == null) {
                return;
            }
            unitOfWork.write(() -> endStored(rollout, endedDescription(rollout, end), null));
        }
        outdated = false;
    }

    private void endStored(StoredRollout rollout, String description, @Nullable String requestedBy) {
        if (repository.endRollout(rollout.version(), rollout.startedAt())) {
            audit.record(description, requestedBy);
        }
    }

    private void publish(RolloutState loaded) {
        RolloutState earlier = state;
        state = loaded;
        if (loaded.isRestarting()) {
            lease.tryTake();
        } else {
            lease.release();
        }
        targets.publish(loaded.target(build.version()));
        if (committedAt != null && !loaded.equals(earlier)) {
            realtime.invalidatePanel(instance.instance(), PanelResource.PANEL_RESOURCE_SETTINGS);
        }
    }

    private static String endedDescription(StoredRollout rollout, RolloutEnd end) {
        return "Update of this modl server and its Minecraft servers to modl " + rollout.version() + " ended: " + end.reason();
    }
}
