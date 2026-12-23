package gg.modl.minecraft.core.evidence;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ReportVoice {
    private ReportVoice() {
    }

    public static boolean offered(PluginServices services, UUID reporter, UUID target) {
        VoiceCaptureService voice = PluginServices.voice();
        return voice != null && !reporter.equals(target) && services.getVoiceCaptureLimiter().available(reporter)
                && voice.offersVoiceCapture(reporter, target);
    }

    public static List<CompletableFuture<VoiceClipOutcome>> capture(PluginServices services, UUID reporter, UUID target,
                                                                    String targetName) {
        VoiceCaptureService voice = PluginServices.voice();
        if (voice == null || !services.getVoiceCaptureLimiter().tryAcquire(reporter)) return Collections.emptyList();
        return voice.captureVoice(VoiceCaptureOrder.report(reporter, target, targetName, System.currentTimeMillis()));
    }
}
