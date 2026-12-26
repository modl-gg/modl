package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.VoiceBufferAnswer;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceBufferRankRequest;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import gg.modl.proto.modl.v1.VoiceCaptureView;
import gg.modl.proto.modl.v1.VoiceOfferAnswer;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import gg.modl.voice.format.VoiceCaptureDeadlines;
import gg.modl.voice.format.VoiceCaptureLimits;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;

final class NetworkVoiceCaptureService implements VoiceCaptureService {
    private static final VoiceClipOutcome NO_SERVER_CONNECTED =
            VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED);

    private final NetworkRoster roster;
    private final RecentPlacements placements;
    private final Predicate<RealtimeEnvelope> sender;
    private final BooleanSupplier voiceEvidence;
    private final BooleanSupplier linkAcceptsVoice;
    private final LongSupplier clock;
    private final PluginLogger logger;
    private final PendingRequests<VoiceClipOutcome> clips;
    private final PendingRequests<Boolean> offers;
    private final PendingRequests<VoiceBufferState> buffers;

    NetworkVoiceCaptureService(NetworkRoster roster, RecentPlacements placements, Predicate<RealtimeEnvelope> sender,
                               BooleanSupplier voiceEvidence, BooleanSupplier linkAcceptsVoice,
                               ScheduledExecutorService scheduler, LongSupplier clock, PluginLogger logger) {
        this.roster = roster;
        this.placements = placements;
        this.sender = sender;
        this.voiceEvidence = voiceEvidence;
        this.linkAcceptsVoice = linkAcceptsVoice;
        this.clock = clock;
        this.logger = logger;
        this.clips = new PendingRequests<>(scheduler);
        this.offers = new PendingRequests<>(scheduler);
        this.buffers = new PendingRequests<>(scheduler);
    }

    @Override
    public CompletableFuture<Boolean> offersVoiceCapture(UUID reporter, UUID target) {
        if (!accepted()) return CompletableFuture.completedFuture(false);
        List<String> shared = sharedServers(reporter, target);
        if (shared.isEmpty()) return CompletableFuture.completedFuture(false);
        Offer offer = new Offer(shared.size());
        for (String server : shared) Futures.whenSucceeded(ask(reporter, target, server), offer::answered, logger);
        return offer.heard;
    }

    @Override
    public CompletableFuture<VoiceBufferState> bufferState(UUID target) {
        if (!voiceEvidence.getAsBoolean()) return CompletableFuture.completedFuture(VoiceBufferState.OFF);
        List<String> servers = accepted() ? capturingServers(target) : Collections.<String>emptyList();
        if (servers.isEmpty()) return CompletableFuture.completedFuture(VoiceBufferState.UNKNOWN);
        BufferQuery query = new BufferQuery(servers.size());
        for (String server : servers) Futures.whenSucceeded(askBuffer(target, server), query::answered, logger);
        return query.result;
    }

    @Override
    public void raiseBuffering(UUID target, VoiceBufferRank rank) {
        if (!accepted()) return;
        for (String server : capturingServers(target)) {
            boolean sent = sender.test(RealtimeEnvelope.newBuilder().setVoiceBufferRank(VoiceBufferRankRequest.newBuilder()
                    .setTargetUuid(target.toString()).setExpectedServer(server).setRank(rank)).build());
            if (!sent) return;
        }
    }

    @Override
    public List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order) {
        if (!accepted()) return noServerConnected();
        UUID reporter = order.getReporter();
        List<String> servers = order.getView() == VoiceCaptureView.VOICE_CAPTURE_VIEW_REPORTER && reporter != null
                ? sharedServers(reporter, order.getTarget())
                : capturingServers(order.getTarget());
        if (servers.isEmpty()) return noServerConnected();
        List<CompletableFuture<VoiceClipOutcome>> outcomes = new ArrayList<>(servers.size());
        for (String server : servers) outcomes.add(request(order, server));
        return Collections.unmodifiableList(outcomes);
    }

    void onResult(VoiceCaptureResult result) {
        clips.answer(result.getRequestId(),
                VoiceClipOutcome.of(result.getOutcome(), result.hasClipId() ? result.getClipId() : null));
    }

    void onOfferAnswer(VoiceOfferAnswer answer) {
        offers.answer(answer.getRequestId(), answer.getHeard());
    }

    void onBufferAnswer(VoiceBufferAnswer answer) {
        buffers.answer(answer.getRequestId(), VoiceBufferState.of(answer.getStatus()));
    }

    void disconnected() {
        clips.failAll(NO_SERVER_CONNECTED);
        offers.failAll(false);
        buffers.failAll(VoiceBufferState.UNKNOWN);
    }

    private List<String> sharedServers(UUID reporter, UUID target) {
        List<String> reporterServers = placements.recentServers(reporter, clock.getAsLong());
        return capturingServers(target, reporterServers::contains);
    }

    private List<String> capturingServers(UUID target) {
        return capturingServers(target, server -> true);
    }

    private List<String> capturingServers(UUID target, Predicate<String> eligible) {
        List<String> servers = new ArrayList<>();
        for (String server : placements.recentServers(target, clock.getAsLong())) {
            if (servers.size() == VoiceCaptureLimits.CLIPS_PER_TICKET) break;
            if (eligible.test(server) && roster.isEnforcedOn(server)) servers.add(server);
        }
        return servers;
    }

    private CompletableFuture<Boolean> ask(UUID reporter, UUID target, String server) {
        String requestId = UUID.randomUUID().toString();
        RealtimeEnvelope query = RealtimeEnvelope.newBuilder().setVoiceOfferQuery(VoiceOfferQuery.newBuilder()
                .setRequestId(requestId)
                .setTargetUuid(target.toString())
                .setReporterUuid(reporter.toString())
                .setExpectedServer(server)).build();
        return offers.submit(requestId, VoiceCaptureDeadlines.OFFER_MILLIS, false, false, () -> sender.test(query));
    }

    private CompletableFuture<VoiceBufferState> askBuffer(UUID target, String server) {
        String requestId = UUID.randomUUID().toString();
        RealtimeEnvelope query = RealtimeEnvelope.newBuilder().setVoiceBufferQuery(VoiceBufferQuery.newBuilder()
                .setRequestId(requestId)
                .setTargetUuid(target.toString())
                .setExpectedServer(server)).build();
        return buffers.submit(requestId, VoiceCaptureDeadlines.OFFER_MILLIS, VoiceBufferState.UNKNOWN,
                VoiceBufferState.UNKNOWN, () -> sender.test(query));
    }

    private CompletableFuture<VoiceClipOutcome> request(VoiceCaptureOrder order, String server) {
        String requestId = UUID.randomUUID().toString();
        VoiceCaptureRequest.Builder request = VoiceCaptureRequest.newBuilder()
                .setRequestId(requestId)
                .setTargetUuid(order.getTarget().toString())
                .setExpectedServer(server)
                .setRequesterKind(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE)
                .setReason(order.getReason())
                .setView(order.getView())
                .setUntilMs(order.getUntilMs());
        if (order.getReporter() != null) request.setReporterUuid(order.getReporter().toString());
        RealtimeEnvelope envelope = RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(request).build();
        return clips.submit(requestId, VoiceCaptureDeadlines.CORE_MILLIS,
                VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TIMED_OUT), NO_SERVER_CONNECTED,
                () -> sender.test(envelope));
    }

    private boolean accepted() {
        return voiceEvidence.getAsBoolean() && linkAcceptsVoice.getAsBoolean();
    }

    private static List<CompletableFuture<VoiceClipOutcome>> noServerConnected() {
        return Collections.singletonList(CompletableFuture.completedFuture(NO_SERVER_CONNECTED));
    }

    private static final class BufferQuery {
        private final CompletableFuture<VoiceBufferState> result = new CompletableFuture<>();
        private int unanswered;
        private VoiceBufferState strongest = VoiceBufferState.OFF;

        private BufferQuery(int asked) {
            this.unanswered = asked;
        }

        private void answered(VoiceBufferState state) {
            VoiceBufferState settled;
            synchronized (this) {
                unanswered--;
                strongest = strongest.strongest(state);
                if (strongest != VoiceBufferState.BUFFERED && unanswered > 0) return;
                settled = strongest;
            }
            result.complete(settled);
        }
    }

    private static final class Offer {
        private final CompletableFuture<Boolean> heard = new CompletableFuture<>();
        private int unanswered;

        private Offer(int asked) {
            this.unanswered = asked;
        }

        private void answered(boolean wasHeard) {
            synchronized (this) {
                unanswered--;
                if (!wasHeard && unanswered > 0) return;
            }
            heard.complete(wasHeard);
        }
    }
}
