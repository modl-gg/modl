package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class SwitchableVoiceService implements VoiceCaptureService {
    private volatile @Nullable VoiceEvidence current;

    public void use(@Nullable VoiceEvidence evidence) {
        current = evidence;
    }

    public @Nullable VoiceEvidence current() {
        return current;
    }

    @Override
    public CompletableFuture<Boolean> offersVoiceCapture(UUID reporter, UUID target) {
        VoiceEvidence evidence = current;
        return CompletableFuture.completedFuture(evidence != null && evidence.offersCapture(reporter, target));
    }

    @Override
    public CompletableFuture<VoiceBufferState> bufferState(UUID target) {
        VoiceEvidence evidence = current;
        return CompletableFuture.completedFuture(evidence == null ? VoiceBufferState.OFF : evidence.bufferState(target));
    }

    @Override
    public void raiseBuffering(UUID target, VoiceBufferRank rank) {
        VoiceEvidence evidence = current;
        if (evidence != null) evidence.raiseBuffering(target, rank);
    }

    @Override
    public List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order) {
        VoiceEvidence evidence = current;
        CompletableFuture<VoiceClipOutcome> outcome = evidence == null
                ? CompletableFuture.completedFuture(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_VOICE_PLUGIN))
                : evidence.capture(order, null);
        return Collections.singletonList(outcome);
    }
}
