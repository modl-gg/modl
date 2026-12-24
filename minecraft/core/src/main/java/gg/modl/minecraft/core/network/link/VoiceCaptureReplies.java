package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.network.VoiceCaptureHandler;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureResult;

final class VoiceCaptureReplies {
    private VoiceCaptureReplies() {
    }

    static void answer(VoiceCaptureHandler handler, VoiceCaptureRequest request, RealtimeConnection connection, PluginLogger logger) {
        Futures.whenComplete(handler.capture(request), (result, failure) -> {
            if (failure != null || result == null) {
                refuse(request, VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED, connection);
            } else {
                send(result, connection);
            }
        }, logger);
    }

    static void refuse(VoiceCaptureRequest request, VoiceCaptureOutcome outcome, RealtimeConnection connection) {
        send(VoiceCaptureResult.newBuilder().setRequestId(request.getRequestId()).setOutcome(outcome).build(), connection);
    }

    private static void send(VoiceCaptureResult result, RealtimeConnection connection) {
        if (!connection.accepts(Topic.TOPIC_NETWORK_VOICE)) return;
        connection.send(RealtimeEnvelope.newBuilder().setVoiceCaptureResult(result).build());
    }
}
