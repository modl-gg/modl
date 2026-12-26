package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.network.ModerationSnapshotListener;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

final class HubModerationSources {
    static final long RETIRE_AFTER_MILLIS = TimeUnit.MINUTES.toMillis(2);
    private static final String SOURCE_PREFIX = "hub:";

    private final ModerationSnapshotListener moderation;
    private final ScheduledExecutorService scheduler;
    private final ModerationRounds rounds = new ModerationRounds();
    private final Set<String> held = new HashSet<>();
    private final Set<String> sentOnThisConnection = new HashSet<>();
    private @Nullable ScheduledFuture<?> retirement;
    private long connection;

    HubModerationSources(ModerationSnapshotListener moderation, ScheduledExecutorService scheduler) {
        this.moderation = moderation;
        this.scheduler = scheduler;
    }

    synchronized void connected() {
        startOver();
        moderation.linkUp();
    }

    synchronized void disconnected() {
        startOver();
        moderation.linkDown();
    }

    synchronized void ended() {
        startOver();
        new ArrayList<>(held).forEach(this::retire);
        moderation.linkDown();
    }

    synchronized void accept(ModerationStateEvent event) {
        String source = SOURCE_PREFIX + event.getSourceInstanceId();
        if (event.getRetired()) {
            rounds.retire(event.getSourceInstanceId());
            retire(source);
            return;
        }
        sentOnThisConnection.add(source);
        if (retirement == null) retirement = scheduleRetirement(connection);
        rounds.accept(event).ifPresent(state -> {
            held.add(source);
            moderation.accept(source, ModerationStateProtos.fromProto(state));
        });
    }

    private void startOver() {
        connection++;
        rounds.clear();
        sentOnThisConnection.clear();
        ScheduledFuture<?> pending = retirement;
        if (pending != null) pending.cancel(false);
        retirement = null;
    }

    private synchronized void retireNotSentOn(long expectedConnection) {
        if (connection != expectedConnection) return;
        List<String> forgotten = new ArrayList<>(held);
        forgotten.removeAll(sentOnThisConnection);
        forgotten.forEach(this::retire);
    }

    private void retire(String source) {
        held.remove(source);
        sentOnThisConnection.remove(source);
        moderation.retire(source);
    }

    private @Nullable ScheduledFuture<?> scheduleRetirement(long currentConnection) {
        try {
            return scheduler.schedule(() -> retireNotSentOn(currentConnection), RETIRE_AFTER_MILLIS, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException stopping) {
            return null;
        }
    }
}
