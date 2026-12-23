package gg.modl.minecraft.core.evidence;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.voice.format.VoiceCaptureLimits;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvidenceCaptureCoordinatorTest {
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final List<String> attached = Collections.synchronizedList(new ArrayList<>());
    private final EvidenceCaptureCoordinator coordinator = new EvidenceCaptureCoordinator(scheduler,
            (ticketId, clipIds) -> {
                for (String clipId : clipIds) attached.add(ticketId + ":" + clipId);
                return CompletableFuture.completedFuture(null);
            }, PluginLogger.fromJul(Logger.getLogger("modl-test")), false, 200L);

    @AfterEach
    void stop() {
        scheduler.shutdownNow();
    }

    @Test
    void theTicketWaitsForTheReplayAndTheClipsThatArriveInTime() throws Exception {
        CompletableFuture<String> replay = new CompletableFuture<>();
        CompletableFuture<VoiceClipOutcome> clip = new CompletableFuture<>();
        EvidenceCaptureCoordinator.Gathering gathering = coordinator.gather(replay, Collections.singletonList(clip));

        clip.complete(VoiceClipOutcome.captured("clip-1"));
        assertFalse(gathering.ready().isDone());
        replay.complete("replay://1");

        EvidenceCapture evidence = gathering.ready().get(5, TimeUnit.SECONDS);
        assertEquals("replay://1", evidence.getReplayUrl());
        assertEquals(Collections.singletonList("clip-1"), evidence.getVoiceClipIds());
    }

    @Test
    void aSlowClipIsAttachedToTheTicketOnceItArrives() throws Exception {
        CompletableFuture<VoiceClipOutcome> slow = new CompletableFuture<>();
        EvidenceCaptureCoordinator.Gathering gathering = coordinator.gather(CompletableFuture.completedFuture(null),
                Collections.singletonList(slow));

        EvidenceCapture evidence = gathering.ready().get(5, TimeUnit.SECONDS);
        assertTrue(evidence.getVoiceClipIds().isEmpty());
        gathering.ticketCreated("ticket-1");
        slow.complete(VoiceClipOutcome.captured("clip-late"));

        assertEquals(Collections.singletonList("ticket-1:clip-late"), attached);
    }

    @Test
    void clipsBeyondWhatATicketCarriesAreAttachedOnceTheTicketExists() throws Exception {
        List<CompletableFuture<VoiceClipOutcome>> clips = new ArrayList<>();
        for (int index = 0; index < VoiceCaptureLimits.CLIPS_PER_TICKET + 2; index++) {
            clips.add(CompletableFuture.completedFuture(VoiceClipOutcome.captured("clip-" + index)));
        }
        EvidenceCaptureCoordinator.Gathering gathering = coordinator.gather(CompletableFuture.completedFuture(null), clips);

        EvidenceCapture evidence = gathering.ready().get(5, TimeUnit.SECONDS);
        assertEquals(VoiceCaptureLimits.CLIPS_PER_TICKET, evidence.getVoiceClipIds().size());
        assertTrue(attached.isEmpty());
        gathering.ticketCreated("ticket-1");

        assertEquals(Arrays.asList("ticket-1:clip-4", "ticket-1:clip-5"), attached);
    }

    @Test
    void failedCapturesAndRefusalsLeaveNoClipAndNeverFailTheTicket() throws Exception {
        CompletableFuture<String> replay = new CompletableFuture<>();
        replay.completeExceptionally(new IllegalStateException("replay failed"));
        CompletableFuture<VoiceClipOutcome> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("upload failed"));
        EvidenceCaptureCoordinator.Gathering gathering = coordinator.gather(replay, Arrays.asList(failed,
                CompletableFuture.completedFuture(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_HEARD))));

        EvidenceCapture evidence = gathering.ready().get(5, TimeUnit.SECONDS);
        assertNull(evidence.getReplayUrl());
        assertTrue(evidence.getVoiceClipIds().isEmpty());
    }

    @Test
    void theSameClipFromTwoServersIsListedOnce() throws Exception {
        EvidenceCaptureCoordinator.Gathering gathering = coordinator.gather(CompletableFuture.completedFuture(null),
                Arrays.asList(CompletableFuture.completedFuture(VoiceClipOutcome.captured("clip-1")),
                        CompletableFuture.completedFuture(VoiceClipOutcome.captured("clip-1")),
                        CompletableFuture.completedFuture(VoiceClipOutcome.captured("clip-2"))));

        assertEquals(Arrays.asList("clip-1", "clip-2"), gathering.ready().get(5, TimeUnit.SECONDS).getVoiceClipIds());
    }
}
