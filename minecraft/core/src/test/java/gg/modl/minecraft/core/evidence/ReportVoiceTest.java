package gg.modl.minecraft.core.evidence;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureLimiter;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportVoiceTest {
    private static final PluginLogger LOGGER = PluginLogger.fromJul(Logger.getLogger("modl-test"));
    private static final UUID REPORTER = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();
    private static final VoiceClipOutcome NOTHING_HEARD =
            VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED);

    private final PluginServices services = TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())));

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void aReportWhoseClipWasRefusedEverywhereCostsNothing() {
        reportUntilTheHourWouldBeUsed(NOTHING_HEARD, NOTHING_HEARD);

        assertTrue(services.getVoiceCaptureLimiter().available(REPORTER));
    }

    @Test
    void aClipSavedOnOneServerUsesTheReport() {
        reportUntilTheHourWouldBeUsed(NOTHING_HEARD, VoiceClipOutcome.captured("clip"));

        assertFalse(services.getVoiceCaptureLimiter().available(REPORTER));
    }

    @Test
    void aCaptureThatMayStillFinishUsesTheReport() {
        reportUntilTheHourWouldBeUsed(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TIMED_OUT));

        assertFalse(services.getVoiceCaptureLimiter().available(REPORTER));
    }

    private void reportUntilTheHourWouldBeUsed(VoiceClipOutcome... outcomes) {
        services.setVoiceCaptureService(new AnsweringCapture(outcomes));
        for (int report = 0; report < VoiceCaptureLimiter.CAPTURES_PER_HOUR; report++) {
            ReportVoice.capture(services, REPORTER, TARGET, "Target", LOGGER);
        }
    }

    private static final class AnsweringCapture implements VoiceCaptureService {
        private final VoiceClipOutcome[] outcomes;

        private AnsweringCapture(VoiceClipOutcome... outcomes) {
            this.outcomes = outcomes;
        }

        @Override
        public CompletableFuture<Boolean> offersVoiceCapture(UUID reporter, UUID target) {
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<VoiceBufferState> bufferState(UUID target) {
            return CompletableFuture.completedFuture(VoiceBufferState.UNKNOWN);
        }

        @Override
        public void raiseBuffering(UUID target, VoiceBufferRank rank) {
        }

        @Override
        public List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order) {
            return Arrays.stream(outcomes).map(CompletableFuture::completedFuture).collect(Collectors.toList());
        }
    }
}
