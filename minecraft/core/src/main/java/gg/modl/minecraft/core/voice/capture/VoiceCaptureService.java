package gg.modl.minecraft.core.voice.capture;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface VoiceCaptureService {
    boolean offersVoiceCapture(UUID reporter, UUID target);

    VoiceBufferState bufferState(UUID target);

    List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order);
}
