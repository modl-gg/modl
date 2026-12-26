package gg.modl.backend.network;

import gg.modl.proto.modl.v1.MemberActionKind;
import gg.modl.proto.modl.v1.MemberActionRequest;
import gg.modl.proto.modl.v1.MemberActionResult;
import gg.modl.proto.modl.v1.MemberActionStatus;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.Topic;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

final class MemberActionRelay {
    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final HostedPlayerIndex hostedPlayers;
    private final MessageRules rules;
    private final PendingRequests<MemberActionResult> pending;

    MemberActionRelay(NetworkSessionRegistry registry, NetworkOutbound outbound, HostedPlayerIndex hostedPlayers,
                      MessageRules rules, Clock clock) {
        this.registry = registry;
        this.outbound = outbound;
        this.hostedPlayers = hostedPlayers;
        this.rules = rules;
        this.pending = new PendingRequests<>(clock, NetworkLimits.ACTION_RESULT_TIMEOUT, NetworkLimits.PENDING_ACTIONS_PER_MEMBER);
    }

    void request(NetworkSession member, MemberActionRequest submitted) {
        MemberActionResult withoutCore = withoutCore(submitted);
        if (!rules.accepts(submitted)) {
            answer(member, withoutCore, MemberActionStatus.MEMBER_ACTION_STATUS_INVALID);
            return;
        }
        boolean proxyCommand = submitted.getKind() == MemberActionKind.MEMBER_ACTION_KIND_PROXY_COMMAND;
        if (!member.rates().memberActions().tryAcquire()
            || (proxyCommand && !member.rates().proxyCommands().tryAcquire())) {
            answer(member, withoutCore, MemberActionStatus.MEMBER_ACTION_STATUS_RATE_LIMITED);
            return;
        }
        if (proxyCommand && !member.proxyCommandsGranted()) {
            answer(member, withoutCore, MemberActionStatus.MEMBER_ACTION_STATUS_NOT_PERMITTED);
            return;
        }
        Optional<NetworkSession> core = coreFor(submitted);
        if (core.isEmpty()) {
            answer(member, withoutCore, MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE);
            return;
        }
        forward(member, submitted, core.get(), withoutCore);
    }

    void result(NetworkSession core, MemberActionResult result) {
        if (!rules.accepts(result)) {
            return;
        }
        pending.complete(result.getRequestId(), core.connectionId())
            .ifPresent(entry -> registry.get(entry.owner())
                .ifPresent(member -> answer(member, entry.value(), result.getStatus())));
    }

    void coreClosed(String connectionId) {
        pending.responderClosed(connectionId).forEach(this::answerWithoutCore);
    }

    void memberClosed(String connectionId) {
        pending.ownerClosed(connectionId);
    }

    void expire() {
        pending.expire();
    }

    private void forward(NetworkSession member, MemberActionRequest submitted, NetworkSession core, MemberActionResult withoutCore) {
        String requestId = submitted.getRequestId();
        if (!core.rates().forwardedActions().tryAcquire()
            || !pending.track(requestId, member.connectionId(), core.connectionId(), withoutCore)) {
            answer(member, withoutCore, MemberActionStatus.MEMBER_ACTION_STATUS_RATE_LIMITED);
            return;
        }
        MemberActionRequest stamped = submitted.toBuilder()
            .setMemberName(member.name())
            .setMemberInstanceId(member.instanceId())
            .setProxyCommandGranted(member.proxyCommandsGranted())
            .build();
        if (!outbound.send(core, RealtimeEnvelope.newBuilder().setMemberAction(stamped).build())) {
            pending.complete(requestId, core.connectionId()).ifPresent(this::answerWithoutCore);
        }
    }

    private Optional<NetworkSession> coreFor(MemberActionRequest request) {
        List<NetworkSession> candidates = registry.cores().stream()
            .filter(core -> core.subscribedTo(Topic.TOPIC_NETWORK_MEMBER_ACTIONS))
            .toList();
        if (request.hasActorUuid()) {
            Optional<String> hosting = hostedPlayers.coreHosting(request.getActorUuid(),
                candidates.stream().map(NetworkSession::connectionId).toList());
            if (hosting.isPresent()) {
                return registry.get(hosting.get());
            }
        }
        return candidates.size() == 1 ? Optional.of(candidates.get(0)) : Optional.empty();
    }

    private void answerWithoutCore(PendingRequests.Entry<MemberActionResult> entry) {
        registry.get(entry.owner())
            .ifPresent(member -> answer(member, entry.value(), MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE));
    }

    private void answer(NetworkSession member, MemberActionResult withoutCore, MemberActionStatus status) {
        if (withoutCore.getRequestId().isEmpty()) {
            return;
        }
        outbound.send(member, RealtimeEnvelope.newBuilder().setMemberActionResult(withoutCore.toBuilder().setStatus(status)).build());
    }

    private static MemberActionResult withoutCore(MemberActionRequest request) {
        MemberActionResult.Builder result = MemberActionResult.newBuilder()
            .setRequestId(request.getRequestId())
            .setStatus(MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE);
        if (request.hasActorUuid()) {
            result.setActorUuid(request.getActorUuid());
        }
        return result.build();
    }
}
