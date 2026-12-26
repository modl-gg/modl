package gg.modl.backend.network;

import gg.modl.backend.media.MediaKind;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ReplayCaptureOutcome;
import gg.modl.proto.modl.v1.ReplayCaptureRequest;
import gg.modl.proto.modl.v1.ReplayCaptureResult;
import gg.modl.proto.modl.v1.ReplayRequestAction;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class CaptureRelay {
    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final NetworkWatchLists watchLists;
    private final CaptureRequests captures;
    private final MessageRules rules;

    void requestReplay(NetworkSession core, ReplayCaptureRequest submitted) {
        String requestId = submitted.getRequestId();
        boolean statusQuery = submitted.getAction() == ReplayRequestAction.REPLAY_REQUEST_ACTION_RECORDING_STATUS;
        RateBucket rate = statusQuery ? core.rates().replayStatusQueries() : core.rates().captureRequests();
        if (!rules.accepts(submitted) || !rate.tryAcquire()) {
            answerReplay(core, requestId, ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_ERROR);
            return;
        }
        Optional<NetworkSession> member = submitted.hasExpectedServer()
            ? registry.memberNamed(submitted.getExpectedServer(), Topic.TOPIC_NETWORK_REPLAY_CAPTURE)
            : Optional.empty();
        if (member.isEmpty()) {
            answerReplay(core, requestId, ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NO_MEMBER);
            return;
        }
        CaptureRequests.Request request =
            CaptureRequests.Request.fromCore(MediaKind.REPLAY, requestId, core, member.get(), submitted.getTargetUuid());
        boolean tracked = statusQuery ? captures.trackReplayStatusQuery(request) : captures.track(request);
        if (!tracked) {
            answerReplay(core, requestId, ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_ERROR);
            return;
        }
        ReplayCaptureRequest stamped = submitted.toBuilder().setRequesterInstanceId(core.instanceId()).build();
        forward(member.get(), request, RealtimeEnvelope.newBuilder().setReplayCaptureRequest(stamped).build());
    }

    void replayResult(NetworkSession member, ReplayCaptureResult result) {
        if (!rules.accepts(result)) {
            return;
        }
        captures.complete(result.getRequestId(), member.connectionId(), MediaKind.REPLAY)
            .flatMap(this::coreOf)
            .ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder().setReplayCaptureResult(result).build()));
    }

    void requestVoice(NetworkSession core, VoiceCaptureRequest submitted) {
        String requestId = submitted.getRequestId();
        if (!rules.accepts(submitted) || !core.rates().voiceCaptureRequests().tryAcquire()) {
            answerVoice(core, requestId, VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED);
            return;
        }
        Optional<NetworkSession> member = submitted.hasExpectedServer()
            ? registry.memberNamed(submitted.getExpectedServer(), Topic.TOPIC_NETWORK_VOICE)
            : Optional.empty();
        if (member.isEmpty()) {
            answerVoice(core, requestId, VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED);
            return;
        }
        CaptureRequests.Request request =
            CaptureRequests.Request.fromCore(MediaKind.VOICE, requestId, core, member.get(), submitted.getTargetUuid());
        if (!captures.track(request)) {
            answerVoice(core, requestId, VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED);
            return;
        }
        VoiceCaptureRequest stamped = submitted.toBuilder()
            .setRequesterKind(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE)
            .setRequesterInstanceId(core.instanceId())
            .clearTicketId()
            .build();
        forward(member.get(), request, RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(stamped).build());
    }

    void voiceResult(NetworkSession host, VoiceCaptureResult result) {
        if (!rules.accepts(result)) {
            return;
        }
        captures.complete(result.getRequestId(), host.connectionId(), MediaKind.VOICE)
            .ifPresent(request -> coreOf(request).ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder()
                .setVoiceCaptureResult(withGrantedClip(result, host, request)).build())));
    }

    Optional<String> requestBackendVoice(BackendVoiceCapture capture) {
        Optional<NetworkSession> host = watchLists.hostOf(capture.targetUuid())
            .filter(candidate -> candidate.subscribedTo(Topic.TOPIC_NETWORK_VOICE));
        if (host.isEmpty()) {
            return Optional.empty();
        }
        String requestId = UUID.randomUUID().toString();
        VoiceCaptureRequest message = capture.toRequest(requestId, host.get().name());
        CaptureRequests.Request request =
            CaptureRequests.Request.fromBackend(requestId, host.get(), capture.targetUuid(), capture.ticketId());
        if (!rules.accepts(message) || !captures.track(request)) {
            return Optional.empty();
        }
        return forward(host.get(), request, RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(message).build())
            ? Optional.of(requestId)
            : Optional.empty();
    }

    void coreClosed(String connectionId) {
        captures.coreClosed(connectionId);
        captures.hostClosed(connectionId);
    }

    void memberClosed(String connectionId) {
        captures.hostClosed(connectionId).forEach(this::answerHostGone);
    }

    void expire() {
        captures.expire().forEach(request -> answerUnfinished(request, ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_TIMED_OUT,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TIMED_OUT));
    }

    private boolean forward(NetworkSession host, CaptureRequests.Request request, RealtimeEnvelope envelope) {
        if (outbound.send(host, envelope)) {
            return true;
        }
        captures.complete(request.requestId(), host.connectionId(), request.kind()).ifPresent(this::answerHostGone);
        return false;
    }

    private void answerHostGone(CaptureRequests.Request request) {
        answerUnfinished(request, ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_MEMBER_DISCONNECTED,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED);
    }

    private void answerUnfinished(CaptureRequests.Request request, ReplayCaptureOutcome replay, VoiceCaptureOutcome voice) {
        coreOf(request).ifPresent(core -> {
            switch (request.kind()) {
                case REPLAY -> answerReplay(core, request.requestId(), replay);
                case VOICE -> answerVoice(core, request.requestId(), voice);
            }
        });
    }

    private VoiceCaptureResult withGrantedClip(VoiceCaptureResult result, NetworkSession host, CaptureRequests.Request request) {
        if (!result.hasClipId() || captures.grantedTo(result.getClipId(), host.name(), request.targetUuid())) {
            return result;
        }
        return VoiceCaptureResult.newBuilder().setRequestId(result.getRequestId())
            .setOutcome(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED).build();
    }

    private Optional<NetworkSession> coreOf(CaptureRequests.Request request) {
        String coreConnectionId = request.coreConnectionId();
        return coreConnectionId == null ? Optional.empty() : registry.get(coreConnectionId);
    }

    private void answerReplay(NetworkSession core, String requestId, ReplayCaptureOutcome outcome) {
        if (requestId.isEmpty()) {
            return;
        }
        outbound.send(core, RealtimeEnvelope.newBuilder()
            .setReplayCaptureResult(ReplayCaptureResult.newBuilder().setRequestId(requestId).setOutcome(outcome))
            .build());
    }

    private void answerVoice(NetworkSession core, String requestId, VoiceCaptureOutcome outcome) {
        if (requestId.isEmpty()) {
            return;
        }
        outbound.send(core, RealtimeEnvelope.newBuilder()
            .setVoiceCaptureResult(VoiceCaptureResult.newBuilder().setRequestId(requestId).setOutcome(outcome))
            .build());
    }
}
