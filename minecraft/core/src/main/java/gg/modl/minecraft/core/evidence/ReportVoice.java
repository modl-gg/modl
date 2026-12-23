package gg.modl.minecraft.core.evidence;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceBufferRank;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ReportVoice {
    private ReportVoice() {
    }

    public static CompletableFuture<Boolean> offered(PluginServices services, UUID reporter, UUID target) {
        VoiceCaptureService voice = PluginServices.voice();
        if (voice == null || reporter.equals(target) || !services.getVoiceCaptureLimiter().available(reporter)) {
            return CompletableFuture.completedFuture(false);
        }
        return voice.offersVoiceCapture(reporter, target).exceptionally(failure -> false);
    }

    public static void reported(UUID target) {
        VoiceCaptureService voice = PluginServices.voice();
        if (voice != null) voice.raiseBuffering(target, VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED);
    }

    public static List<CompletableFuture<VoiceClipOutcome>> capture(PluginServices services, UUID reporter, UUID target,
                                                                    String targetName) {
        VoiceCaptureService voice = PluginServices.voice();
        if (voice == null || !services.getVoiceCaptureLimiter().tryAcquire(reporter)) return Collections.emptyList();
        return voice.captureVoice(VoiceCaptureOrder.report(reporter, target, targetName, System.currentTimeMillis()));
    }
}
