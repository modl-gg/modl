package gg.modl.minecraft.core.staff.action;

import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceBufferRank;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class RecordingVoiceCapture implements VoiceCaptureService {
    private final List<String> raised = new ArrayList<>();

    public List<String> raised() {
        return raised;
    }

    @Override
    public CompletableFuture<Boolean> offersVoiceCapture(UUID reporter, UUID target) {
        return CompletableFuture.completedFuture(false);
    }

    @Override
    public CompletableFuture<VoiceBufferState> bufferState(UUID target) {
        return CompletableFuture.completedFuture(VoiceBufferState.UNKNOWN);
    }

    @Override
    public void raiseBuffering(UUID target, VoiceBufferRank rank) {
        raised.add(target + ":" + rank);
    }

    @Override
    public List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order) {
        return Collections.emptyList();
    }
}
