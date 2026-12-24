package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.core.network.VoiceCaptureHandler;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Uuids;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import gg.modl.proto.modl.v1.VoiceBufferRankRequest;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class MemberVoiceCapture implements VoiceCaptureHandler {
    private final Supplier<@Nullable VoiceEvidence> evidence;
    private final PluginLogger logger;
    private final LongSupplier clock;

    public MemberVoiceCapture(Supplier<@Nullable VoiceEvidence> evidence, PluginLogger logger, LongSupplier clock) {
        this.evidence = evidence;
        this.logger = logger;
        this.clock = clock;
    }

    @Override
    public CompletableFuture<VoiceCaptureResult> capture(VoiceCaptureRequest request) {
        VoiceEvidence current = evidence.get();
        UUID target;
        try {
            target = UUID.fromString(request.getTargetUuid());
        } catch (IllegalArgumentException malformed) {
            return answered(request, VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED));
        }
        if (current == null) {
            return answered(request, VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_VOICE_PLUGIN));
        }
        UUID reporter = request.hasReporterUuid() ? Uuids.parse(request.getReporterUuid()) : null;
        VoiceCaptureOrder order = VoiceCaptureOrder.builder()
                .target(target)
                .targetName(current.nameOf(target))
                .reason(request.getReason())
                .view(request.getView())
                .reporter(reporter)
                .serverName(request.getExpectedServer().isEmpty() ? null : request.getExpectedServer())
                .untilMs(request.hasUntilMs() ? request.getUntilMs() : clock.getAsLong())
                .build();
        CompletableFuture<VoiceCaptureResult> result = new CompletableFuture<>();
        Futures.whenComplete(current.capture(order, request.getRequestId()), (outcome, failure) -> {
            if (failure != null || outcome == null) {
                logger.warning("[voice] A network voice capture failed"
                        + (failure == null ? "" : ": " + failure.getMessage()));
                result.complete(resultOf(request, VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED)));
                return;
            }
            result.complete(resultOf(request, outcome));
        }, logger);
        return result;
    }

    @Override
    public boolean offers(VoiceOfferQuery query) {
        VoiceEvidence current = evidence.get();
        UUID target = Uuids.parse(query.getTargetUuid());
        UUID reporter = Uuids.parse(query.getReporterUuid());
        return current != null && target != null && reporter != null && current.offersCapture(reporter, target);
    }

    @Override
    public VoiceBufferState bufferState(VoiceBufferQuery query) {
        VoiceEvidence current = evidence.get();
        UUID target = Uuids.parse(query.getTargetUuid());
        return current == null || target == null ? VoiceBufferState.OFF : current.bufferState(target);
    }

    @Override
    public void raiseBuffering(VoiceBufferRankRequest request) {
        VoiceEvidence current = evidence.get();
        UUID target = Uuids.parse(request.getTargetUuid());
        if (current != null && target != null) current.raiseBuffering(target, request.getRank());
    }

    private static CompletableFuture<VoiceCaptureResult> answered(VoiceCaptureRequest request, VoiceClipOutcome outcome) {
        return CompletableFuture.completedFuture(resultOf(request, outcome));
    }

    static VoiceCaptureResult resultOf(VoiceCaptureRequest request, VoiceClipOutcome outcome) {
        VoiceCaptureResult.Builder result = VoiceCaptureResult.newBuilder()
                .setRequestId(request.getRequestId())
                .setOutcome(outcome.getOutcome());
        String clipId = outcome.getClipId();
        if (clipId != null) result.setClipId(clipId);
        return result.build();
    }
}
