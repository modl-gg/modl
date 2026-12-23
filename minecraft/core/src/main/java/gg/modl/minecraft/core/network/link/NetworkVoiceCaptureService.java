package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

final class NetworkVoiceCaptureService implements VoiceCaptureService {
    static final long RESULT_TIMEOUT_SECONDS = 200L;
    static final int REQUESTED_SECONDS = 300;

    private final NetworkRoster roster;
    private final RecentPlacements placements;
    private final Predicate<RealtimeEnvelope> sender;
    private final BooleanSupplier voiceAccepted;
    private final ScheduledExecutorService scheduler;
    private final LongSupplier clock;
    private final Map<String, PendingClip> pending = new ConcurrentHashMap<>();

    NetworkVoiceCaptureService(NetworkRoster roster, RecentPlacements placements, Predicate<RealtimeEnvelope> sender,
                               BooleanSupplier voiceAccepted, ScheduledExecutorService scheduler, LongSupplier clock) {
        this.roster = roster;
        this.placements = placements;
        this.sender = sender;
        this.voiceAccepted = voiceAccepted;
        this.scheduler = scheduler;
        this.clock = clock;
    }

    @Override
    public boolean offersVoiceCapture(UUID reporter, UUID target) {
        if (!voiceAccepted.getAsBoolean()) return false;
        long since = clock.getAsLong() - RecentPlacements.KEEP_MILLIS;
        for (String server : placements.serversSince(target, since)) {
            if (roster.isEnforcedOn(server) && placements.serversSince(reporter, since).contains(server)) return true;
        }
        return false;
    }

    @Override
    public VoiceBufferState bufferState(UUID target) {
        if (!voiceAccepted.getAsBoolean()) return VoiceBufferState.OFF;
        return capturingServers(target).isEmpty() ? VoiceBufferState.NOT_BUFFERED : VoiceBufferState.ON_NETWORK_SERVERS;
    }

    @Override
    public List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order) {
        if (!voiceAccepted.getAsBoolean()) return Collections.singletonList(refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED));
        List<String> servers = capturingServers(order.getTarget());
        if (servers.isEmpty()) return Collections.singletonList(refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED));
        List<CompletableFuture<VoiceClipOutcome>> outcomes = new ArrayList<>(servers.size());
        for (String server : servers) outcomes.add(request(order, server));
        return Collections.unmodifiableList(outcomes);
    }

    void onResult(VoiceCaptureResult result) {
        finish(result.getRequestId(), VoiceClipOutcome.of(result.getOutcome(), result.hasClipId() ? result.getClipId() : null));
    }

    void disconnected() {
        for (String requestId : new ArrayList<>(pending.keySet())) {
            finish(requestId, VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED));
        }
    }

    private List<String> capturingServers(UUID target) {
        List<String> servers = new ArrayList<>();
        for (String server : placements.serversSince(target, clock.getAsLong() - RecentPlacements.KEEP_MILLIS)) {
            if (roster.isEnforcedOn(server)) servers.add(server);
        }
        return servers;
    }

    private CompletableFuture<VoiceClipOutcome> request(VoiceCaptureOrder order, String server) {
        String requestId = UUID.randomUUID().toString();
        PendingClip clip = new PendingClip();
        pending.put(requestId, clip);
        try {
            clip.expireWith(scheduler.schedule(() -> finish(requestId,
                    VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TIMED_OUT)), RESULT_TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } catch (RejectedExecutionException stopped) {
            pending.remove(requestId);
            return refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED);
        }
        VoiceCaptureRequest.Builder request = VoiceCaptureRequest.newBuilder()
                .setRequestId(requestId)
                .setTargetUuid(order.getTarget().toString())
                .setExpectedServer(server)
                .setRequesterKind(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE)
                .setSeconds(REQUESTED_SECONDS)
                .setReason(order.getReason())
                .setView(order.getView())
                .setUntilMs(order.getUntilMs());
        if (order.getReporter() != null) request.setReporterUuid(order.getReporter().toString());
        if (!sender.test(RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(request).build())) {
            finish(requestId, VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED));
        }
        return clip.outcome;
    }

    private void finish(String requestId, VoiceClipOutcome outcome) {
        PendingClip waiting = pending.remove(requestId);
        if (waiting != null) waiting.complete(outcome);
    }

    private static CompletableFuture<VoiceClipOutcome> refused(VoiceCaptureOutcome outcome) {
        return CompletableFuture.completedFuture(VoiceClipOutcome.refused(outcome));
    }

    private static final class PendingClip {
        private final CompletableFuture<VoiceClipOutcome> outcome = new CompletableFuture<>();
        private @Nullable ScheduledFuture<?> timeout;

        private synchronized void expireWith(ScheduledFuture<?> scheduled) {
            if (outcome.isDone()) {
                scheduled.cancel(false);
                return;
            }
            timeout = scheduled;
        }

        private void complete(VoiceClipOutcome answer) {
            ScheduledFuture<?> scheduled;
            synchronized (this) {
                scheduled = timeout;
                timeout = null;
            }
            if (scheduled != null) scheduled.cancel(false);
            outcome.complete(answer);
        }
    }
}
