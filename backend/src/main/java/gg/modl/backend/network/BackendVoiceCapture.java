package gg.modl.backend.network;

import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceCaptureView;
import java.time.Instant;

public record BackendVoiceCapture(String targetUuid, String ticketId, Instant until, boolean conversation) {
    public static BackendVoiceCapture liveFlag(String targetUuid, String ticketId, Instant until, VoiceChatSettings settings) {
        return new BackendVoiceCapture(targetUuid, ticketId, until, settings.conversationContext());
    }

    VoiceCaptureRequest toRequest(String requestId, String serverName) {
        return VoiceCaptureRequest.newBuilder()
            .setRequestId(requestId)
            .setTargetUuid(targetUuid)
            .setExpectedServer(serverName)
            .setRequesterKind(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_BACKEND)
            .setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_LIVE_FLAG)
            .setView(conversation ? VoiceCaptureView.VOICE_CAPTURE_VIEW_CONVERSATION : VoiceCaptureView.VOICE_CAPTURE_VIEW_TARGET_ONLY)
            .setTicketId(ticketId)
            .setUntilMs(until.toEpochMilli())
            .build();
    }
}
