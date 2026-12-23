package gg.modl.minecraft.features.voice.evidence;

import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RecentVoiceClipsTest {
    private static final UUID TARGET = UUID.randomUUID();
    private static final long STARTED_AT = 1_000_000L;

    private final RecentVoiceClips clips = new RecentVoiceClips();

    @Test
    void aClipThatCoversEverythingTheReporterHeardIsReused() {
        clips.remember(TARGET, "clip-1", STARTED_AT + 60_000L, manifest(1_000, 5_000));

        assertEquals("clip-1", clips.covering(TARGET, Collections.singletonList(
                new TimeSpan(STARTED_AT + 1_200, STARTED_AT + 4_800)), STARTED_AT + 61_000L, 60_000L));
    }

    @Test
    void speechTheClipDoesNotHoldNeedsANewClip() {
        clips.remember(TARGET, "clip-1", STARTED_AT + 60_000L, manifest(1_000, 5_000));

        assertNull(clips.covering(TARGET, Arrays.asList(new TimeSpan(STARTED_AT + 1_200, STARTED_AT + 4_800),
                new TimeSpan(STARTED_AT + 7_000, STARTED_AT + 8_000)), STARTED_AT + 61_000L, 60_000L));
    }

    @Test
    void aClipOlderThanTheClipLengthIsNotReused() {
        clips.remember(TARGET, "clip-1", STARTED_AT + 60_000L, manifest(1_000, 5_000));

        assertNull(clips.covering(TARGET, Collections.singletonList(new TimeSpan(STARTED_AT + 1_200, STARTED_AT + 4_800)),
                STARTED_AT + 60_000L + 60_001L, 60_000L));
    }

    @Test
    void nothingHeardReusesNothing() {
        clips.remember(TARGET, "clip-1", STARTED_AT + 60_000L, manifest(1_000, 5_000));

        assertNull(clips.covering(TARGET, Collections.<TimeSpan>emptyList(), STARTED_AT + 61_000L, 60_000L));
    }

    private static VoiceClipManifest manifest(int fromMs, int toMs) {
        return VoiceClipManifest.newBuilder()
                .setClipStartedAtMs(STARTED_AT)
                .addTracks(VoiceTrack.newBuilder().setRole(VoiceTrackRole.VOICE_TRACK_ROLE_TARGET)
                        .addSpans(VoiceSpan.newBuilder().setStartMs(fromMs).setEndMs(toMs)))
                .build();
    }
}
