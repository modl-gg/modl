package gg.modl.minecraft.core.voice.capture;

import gg.modl.proto.modl.v1.VoiceBufferRank;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface VoiceCaptureService {
    CompletableFuture<Boolean> offersVoiceCapture(UUID reporter, UUID target);

    CompletableFuture<VoiceBufferState> bufferState(UUID target);

    void raiseBuffering(UUID target, VoiceBufferRank rank);

    List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order);
}
