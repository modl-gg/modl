package gg.modl.backend.network;

import com.google.protobuf.Message;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.proto.modl.v1.VoiceBufferAnswer;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import gg.modl.proto.modl.v1.VoiceBufferRankRequest;
import gg.modl.proto.modl.v1.VoiceBufferStatus;
import gg.modl.proto.modl.v1.VoiceOfferAnswer;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import java.time.Clock;
import java.util.Optional;

final class VoiceQueryRelay {
    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final MessageRules rules;
    private final PendingRequests<RealtimeEnvelope> offers;
    private final PendingRequests<RealtimeEnvelope> bufferQueries;

    VoiceQueryRelay(NetworkSessionRegistry registry, NetworkOutbound outbound, MessageRules rules, Clock clock) {
        this.registry = registry;
        this.outbound = outbound;
        this.rules = rules;
        this.offers = pendingQueries(clock);
        this.bufferQueries = pendingQueries(clock);
    }

    void offer(NetworkSession core, VoiceOfferQuery query) {
        ask(core, offers, new Query(query, query.getRequestId(), query.getExpectedServer(),
            RealtimeEnvelope.newBuilder().setVoiceOfferQuery(query).build(), notHeard(query.getRequestId())));
    }

    void offerAnswer(NetworkSession member, VoiceOfferAnswer answer) {
        relay(member, offers, answer, answer.getRequestId(), RealtimeEnvelope.newBuilder().setVoiceOfferAnswer(answer).build());
    }

    void bufferQuery(NetworkSession core, VoiceBufferQuery query) {
        ask(core, bufferQueries, new Query(query, query.getRequestId(), query.getExpectedServer(),
            RealtimeEnvelope.newBuilder().setVoiceBufferQuery(query).build(), notBuffered(query.getRequestId())));
    }

    void bufferAnswer(NetworkSession member, VoiceBufferAnswer answer) {
        relay(member, bufferQueries, answer, answer.getRequestId(),
            RealtimeEnvelope.newBuilder().setVoiceBufferAnswer(answer).build());
    }

    void bufferRank(NetworkSession core, VoiceBufferRankRequest request) {
        if (!rules.accepts(request) || !core.rates().voiceQueries().tryAcquire()) {
            return;
        }
        registry.memberNamed(request.getExpectedServer(), Topic.TOPIC_NETWORK_VOICE)
            .ifPresent(member -> outbound.send(member, RealtimeEnvelope.newBuilder().setVoiceBufferRank(request).build()));
    }

    void coreClosed(String connectionId) {
        offers.ownerClosed(connectionId);
        bufferQueries.ownerClosed(connectionId);
    }

    void memberClosed(String connectionId) {
        offers.responderClosed(connectionId).forEach(this::answerUnanswered);
        bufferQueries.responderClosed(connectionId).forEach(this::answerUnanswered);
    }

    void expire() {
        offers.expire().forEach(this::answerUnanswered);
        bufferQueries.expire().forEach(this::answerUnanswered);
    }

    private void ask(NetworkSession core, PendingRequests<RealtimeEnvelope> pending, Query query) {
        Optional<NetworkSession> member = rules.accepts(query.message()) && core.rates().voiceQueries().tryAcquire()
            ? registry.memberNamed(query.server(), Topic.TOPIC_NETWORK_VOICE)
            : Optional.empty();
        if (member.isEmpty()
            || !pending.track(query.requestId(), core.connectionId(), member.get().connectionId(), query.unanswered())) {
            if (!query.requestId().isEmpty()) {
                outbound.send(core, query.unanswered());
            }
            return;
        }
        if (!outbound.send(member.get(), query.forwarded())) {
            pending.complete(query.requestId(), member.get().connectionId()).ifPresent(this::answerUnanswered);
        }
    }

    private void relay(NetworkSession member, PendingRequests<RealtimeEnvelope> pending, Message answer, String requestId,
                       RealtimeEnvelope forwarded) {
        if (!rules.accepts(answer)) {
            return;
        }
        pending.complete(requestId, member.connectionId())
            .flatMap(entry -> registry.get(entry.owner()))
            .ifPresent(core -> outbound.send(core, forwarded));
    }

    private void answerUnanswered(PendingRequests.Entry<RealtimeEnvelope> entry) {
        registry.get(entry.owner()).ifPresent(core -> outbound.send(core, entry.value()));
    }

    private static PendingRequests<RealtimeEnvelope> pendingQueries(Clock clock) {
        return new PendingRequests<>(clock, NetworkLimits.VOICE_OFFER_DEADLINE, NetworkLimits.PENDING_VOICE_OFFERS_PER_CORE);
    }

    private static RealtimeEnvelope notHeard(String requestId) {
        return RealtimeEnvelope.newBuilder()
            .setVoiceOfferAnswer(VoiceOfferAnswer.newBuilder().setRequestId(requestId).setHeard(false))
            .build();
    }

    private static RealtimeEnvelope notBuffered(String requestId) {
        return RealtimeEnvelope.newBuilder()
            .setVoiceBufferAnswer(VoiceBufferAnswer.newBuilder().setRequestId(requestId)
                .setStatus(VoiceBufferStatus.VOICE_BUFFER_STATUS_NOT_BUFFERED))
            .build();
    }

    private record Query(Message message, String requestId, String server, RealtimeEnvelope forwarded, RealtimeEnvelope unanswered) {
    }
}
