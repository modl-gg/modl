package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.evidence.EvidenceCapture;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceBufferRankRequest;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import gg.modl.proto.modl.v1.VoiceOfferAnswer;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import gg.modl.voice.format.VoiceCaptureDeadlines;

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
    private final NetworkRoster roster;
    private final RecentPlacements placements;
    private final Predicate<RealtimeEnvelope> sender;
    private final BooleanSupplier voiceAccepted;
    private final ScheduledExecutorService scheduler;
    private final LongSupplier clock;
    private final Map<String, Pending<VoiceClipOutcome>> pendingClips = new ConcurrentHashMap<>();
    private final Map<String, Offer> pendingOffers = new ConcurrentHashMap<>();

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
    public CompletableFuture<Boolean> offersVoiceCapture(UUID reporter, UUID target) {
        if (!voiceAccepted.getAsBoolean()) return CompletableFuture.completedFuture(false);
        List<String> shared = new ArrayList<>(capturingServers(target));
        shared.retainAll(placements.recentServers(reporter, clock.getAsLong()));
        if (shared.isEmpty()) return CompletableFuture.completedFuture(false);
        Offer offer = new Offer(shared.size());
        for (String server : shared) ask(offer, reporter, target, server);
        return offer.heard;
    }

    @Override
    public VoiceBufferState bufferState(UUID target) {
        if (!voiceAccepted.getAsBoolean()) return VoiceBufferState.OFF;
        return capturingServers(target).isEmpty() ? VoiceBufferState.NOT_BUFFERED : VoiceBufferState.ON_NETWORK_SERVERS;
    }

    @Override
    public void raiseBuffering(UUID target, VoiceBufferRank rank) {
        if (!voiceAccepted.getAsBoolean()) return;
        for (String server : capturingServers(target)) {
            boolean sent = sender.test(RealtimeEnvelope.newBuilder().setVoiceBufferRank(VoiceBufferRankRequest.newBuilder()
                    .setTargetUuid(target.toString()).setExpectedServer(server).setRank(rank)).build());
            if (!sent) return;
        }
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
        Pending<VoiceClipOutcome> waiting = pendingClips.remove(result.getRequestId());
        if (waiting != null) waiting.complete(VoiceClipOutcome.of(result.getOutcome(), result.hasClipId() ? result.getClipId() : null));
    }

    void onOfferAnswer(VoiceOfferAnswer answer) {
        Offer offer = pendingOffers.remove(answer.getRequestId());
        if (offer != null) offer.answered(answer.getHeard());
    }

    void disconnected() {
        for (String requestId : new ArrayList<>(pendingClips.keySet())) {
            Pending<VoiceClipOutcome> waiting = pendingClips.remove(requestId);
            if (waiting != null) waiting.complete(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED));
        }
        for (String requestId : new ArrayList<>(pendingOffers.keySet())) {
            Offer offer = pendingOffers.remove(requestId);
            if (offer != null) offer.answered(false);
        }
    }

    private List<String> capturingServers(UUID target) {
        List<String> servers = new ArrayList<>();
        for (String server : placements.recentServers(target, clock.getAsLong())) {
            if (servers.size() == EvidenceCapture.MAX_VOICE_CLIPS) break;
            if (roster.isEnforcedOn(server)) servers.add(server);
        }
        return servers;
    }

    private void ask(Offer offer, UUID reporter, UUID target, String server) {
        String requestId = UUID.randomUUID().toString();
        pendingOffers.put(requestId, offer);
        if (!expireLater(requestId, offer, VoiceCaptureDeadlines.OFFER_MILLIS)) {
            pendingOffers.remove(requestId);
            offer.answered(false);
            return;
        }
        VoiceOfferQuery query = VoiceOfferQuery.newBuilder()
                .setRequestId(requestId)
                .setTargetUuid(target.toString())
                .setReporterUuid(reporter.toString())
                .setExpectedServer(server)
                .build();
        if (!sender.test(RealtimeEnvelope.newBuilder().setVoiceOfferQuery(query).build()) && pendingOffers.remove(requestId) != null) {
            offer.answered(false);
        }
    }

    private boolean expireLater(String requestId, Offer offer, long delayMillis) {
        try {
            offer.expireWith(scheduler.schedule(() -> {
                if (pendingOffers.remove(requestId) != null) offer.answered(false);
            }, delayMillis, TimeUnit.MILLISECONDS));
            return true;
        } catch (RejectedExecutionException stopped) {
            return false;
        }
    }

    private CompletableFuture<VoiceClipOutcome> request(VoiceCaptureOrder order, String server) {
        String requestId = UUID.randomUUID().toString();
        Pending<VoiceClipOutcome> clip = new Pending<>();
        pendingClips.put(requestId, clip);
        try {
            clip.expireWith(scheduler.schedule(() -> {
                Pending<VoiceClipOutcome> waiting = pendingClips.remove(requestId);
                if (waiting != null) waiting.complete(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TIMED_OUT));
            }, VoiceCaptureDeadlines.CORE_MILLIS, TimeUnit.MILLISECONDS));
        } catch (RejectedExecutionException stopped) {
            pendingClips.remove(requestId);
            return refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED);
        }
        VoiceCaptureRequest.Builder request = VoiceCaptureRequest.newBuilder()
                .setRequestId(requestId)
                .setTargetUuid(order.getTarget().toString())
                .setExpectedServer(server)
                .setRequesterKind(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE)
                .setReason(order.getReason())
                .setView(order.getView())
                .setUntilMs(order.getUntilMs());
        if (order.getReporter() != null) request.setReporterUuid(order.getReporter().toString());
        if (!sender.test(RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(request).build())) {
            Pending<VoiceClipOutcome> waiting = pendingClips.remove(requestId);
            if (waiting != null) waiting.complete(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED));
        }
        return clip.result;
    }

    private static CompletableFuture<VoiceClipOutcome> refused(VoiceCaptureOutcome outcome) {
        return CompletableFuture.completedFuture(VoiceClipOutcome.refused(outcome));
    }

    private static class Pending<T> {
        final CompletableFuture<T> result = new CompletableFuture<>();
        private final List<ScheduledFuture<?>> timeouts = new ArrayList<>();

        synchronized void expireWith(ScheduledFuture<?> scheduled) {
            if (result.isDone()) {
                scheduled.cancel(false);
                return;
            }
            timeouts.add(scheduled);
        }

        void complete(T answer) {
            List<ScheduledFuture<?>> scheduled;
            synchronized (this) {
                scheduled = new ArrayList<>(timeouts);
                timeouts.clear();
            }
            for (ScheduledFuture<?> timeout : scheduled) timeout.cancel(false);
            result.complete(answer);
        }
    }

    private static final class Offer extends Pending<Boolean> {
        private final CompletableFuture<Boolean> heard = result;
        private int unanswered;

        private Offer(int asked) {
            this.unanswered = asked;
        }

        private void answered(boolean wasHeard) {
            boolean settled;
            synchronized (this) {
                unanswered--;
                settled = wasHeard || unanswered <= 0;
            }
            if (settled) complete(wasHeard);
        }
    }
}
