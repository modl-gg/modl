package gg.modl.minecraft.core.evidence;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;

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
                                                                    String targetName, PluginLogger logger) {
        VoiceCaptureService voice = PluginServices.voice();
        if (voice == null || !services.getVoiceCaptureLimiter().tryAcquire(reporter)) return Collections.emptyList();
        List<CompletableFuture<VoiceClipOutcome>> outcomes =
                voice.captureVoice(VoiceCaptureOrder.report(reporter, target, targetName, System.currentTimeMillis()));
        Futures.whenSucceeded(CompletableFuture.allOf(outcomes.toArray(new CompletableFuture<?>[0])), finished -> {
            if (outcomes.stream().map(CompletableFuture::join).allMatch(ReportVoice::savedNothing)) {
                services.getVoiceCaptureLimiter().giveBack(reporter);
            }
        }, logger);
        return outcomes;
    }

    private static boolean savedNothing(VoiceClipOutcome outcome) {
        return !outcome.isCaptured() && outcome.getOutcome() != VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TIMED_OUT;
    }
}
