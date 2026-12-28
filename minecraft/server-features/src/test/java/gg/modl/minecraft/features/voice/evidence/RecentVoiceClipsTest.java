package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class RecentVoiceClipsTest {
    private static final UUID TARGET = UUID.randomUUID();
    private static final UUID REPORTER = UUID.randomUUID();
    private static final long STARTED_AT = 1_000_000L;
    private static final List<TimeSpan> HEARD = Collections.singletonList(new TimeSpan(STARTED_AT + 1_200, STARTED_AT + 4_800));

    private final RecentVoiceClips clips = new RecentVoiceClips();

    @Test
    void aClipThatCoversEverythingTheReporterHeardIsReused() {
        CompletableFuture<VoiceClipOutcome> clip = new CompletableFuture<>();
        remember(clip, manifest(1_000, 5_000));

        assertSame(clip, clips.covering(REPORTER, TARGET, HEARD, STARTED_AT + 61_000L, 60_000L));
    }

    @Test
    void aClipOfWhatOneReporterHeardIsNeverGivenToAnother() {
        remember(new CompletableFuture<>(), manifest(1_000, 5_000));

        assertNull(clips.covering(UUID.randomUUID(), TARGET, HEARD, STARTED_AT + 61_000L, 60_000L));
    }

    @Test
    void aCaptureStillRunningIsSharedWithAReportOfTheSameSpeech() {
        CompletableFuture<VoiceClipOutcome> running = new CompletableFuture<>();
        clips.track(REPORTER, TARGET, Collections.singletonList(new TimeSpan(STARTED_AT + 1_000, STARTED_AT + 5_000)),
                STARTED_AT + 60_000L, running);

        assertSame(running, clips.covering(REPORTER, TARGET, HEARD, STARTED_AT + 60_500L, 60_000L));
    }

    @Test
    void aRefusedCaptureIsNeverShared() {
        CompletableFuture<VoiceClipOutcome> refused = new CompletableFuture<>();
        clips.track(REPORTER, TARGET, Collections.singletonList(new TimeSpan(STARTED_AT + 1_000, STARTED_AT + 5_000)),
                STARTED_AT + 60_000L, refused);
        refused.complete(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_UPLOAD_FAILED));

        assertNull(clips.covering(REPORTER, TARGET, HEARD, STARTED_AT + 60_500L, 60_000L));
    }

    @Test
    void aClipWhoseUploadFailedIsForgotten() {
        CompletableFuture<VoiceClipOutcome> outcome = new CompletableFuture<>();
        RecentVoiceClips.Tracked tracked = clips.track(REPORTER, TARGET, HEARD, STARTED_AT + 60_000L, outcome);
        tracked.captured(manifest(1_000, 5_000));
        outcome.complete(VoiceClipOutcome.captured("clip-1"));

        tracked.forget();

        assertNull(clips.covering(REPORTER, TARGET, HEARD, STARTED_AT + 61_000L, 60_000L));
    }

    @Test
    void speechTheClipDoesNotHoldNeedsANewClip() {
        remember(new CompletableFuture<>(), manifest(1_000, 5_000));

        assertNull(clips.covering(REPORTER, TARGET, Arrays.asList(new TimeSpan(STARTED_AT + 1_200, STARTED_AT + 4_800),
                new TimeSpan(STARTED_AT + 7_000, STARTED_AT + 8_000)), STARTED_AT + 61_000L, 60_000L));
    }

    @Test
    void aClipOlderThanTheBufferWindowIsNotReused() {
        remember(new CompletableFuture<>(), manifest(1_000, 5_000));

        assertNull(clips.covering(REPORTER, TARGET, HEARD, STARTED_AT + 60_000L + 60_001L, 60_000L));
    }

    @Test
    void nothingHeardReusesNothing() {
        remember(new CompletableFuture<>(), manifest(1_000, 5_000));

        assertNull(clips.covering(REPORTER, TARGET, Collections.<TimeSpan>emptyList(), STARTED_AT + 61_000L, 60_000L));
    }

    private void remember(CompletableFuture<VoiceClipOutcome> outcome, VoiceClipManifest manifest) {
        clips.track(REPORTER, TARGET, Collections.singletonList(new TimeSpan(STARTED_AT, STARTED_AT + 60_000L)), STARTED_AT + 60_000L, outcome)
                .captured(manifest);
        outcome.complete(VoiceClipOutcome.captured("clip-1"));
    }

    private static VoiceClipManifest manifest(int fromMs, int toMs) {
        return VoiceClipManifest.newBuilder()
                .setClipStartedAtMs(STARTED_AT)
                .addTracks(VoiceTrack.newBuilder().setRole(VoiceTrackRole.VOICE_TRACK_ROLE_TARGET)
                        .addSpans(VoiceSpan.newBuilder().setStartMs(fromMs).setEndMs(toMs)))
                .build();
    }
}
