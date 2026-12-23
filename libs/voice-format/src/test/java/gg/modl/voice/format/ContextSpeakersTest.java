package gg.modl.voice.format;

import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ContextSpeakersTest {
    private static final String TARGET = "00000000-0000-4000-8000-000000000001";
    private static final String REPORTER = "00000000-0000-4000-8000-000000000002";
    private static final String FIRST = "00000000-0000-4000-8000-000000000010";
    private static final String SECOND = "00000000-0000-4000-8000-000000000011";
    private static final String THIRD = "00000000-0000-4000-8000-000000000012";

    @Test
    void theQuietestContextSpeakersGoFirstWithTheEarliestTrackWinningTies() {
        VoiceClipManifest manifest = manifest(
                track(TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 1),
                track(REPORTER, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, 1),
                track(SECOND, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 300),
                track(THIRD, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 900),
                track(FIRST, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 300));

        assertEquals(Arrays.asList(SECOND, FIRST), ContextSpeakers.quietestBeyond(manifest, Collections.<String>emptySet(), 1));
        assertEquals(Collections.singletonList(SECOND), ContextSpeakers.quietestBeyond(manifest, Collections.<String>emptySet(), 2));
        assertEquals(Collections.<String>emptyList(), ContextSpeakers.quietestBeyond(manifest, Collections.<String>emptySet(), 3));
    }

    @Test
    void speechIsSummedPerSpeakerAndRemovedSpeakersDoNotCount() {
        VoiceClipManifest manifest = manifest(
                track(TARGET, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, 1),
                track(FIRST, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 200),
                track(SECOND, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 300),
                track(FIRST, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 200),
                track(THIRD, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, 100));

        assertEquals(Collections.singletonList(SECOND),
                ContextSpeakers.quietestBeyond(manifest, new HashSet<>(Collections.singletonList(THIRD)), 1));
        assertEquals(Arrays.asList(THIRD, SECOND, FIRST), ContextSpeakers.quietestBeyond(manifest, Collections.<String>emptySet(), 0));
    }

    private static VoiceClipManifest manifest(VoiceTrack... tracks) {
        VoiceClipManifest.Builder manifest = VoiceClipManifest.newBuilder().setTargetUuid(TARGET);
        for (int index = 0; index < tracks.length; index++) manifest.addTracks(tracks[index].toBuilder().setIndex(index));
        return manifest.build();
    }

    private static VoiceTrack track(String speaker, VoiceTrackRole role, int speechMs) {
        return VoiceTrack.newBuilder().setSpeakerUuid(speaker).setRole(role).setSpeechMs(speechMs).build();
    }
}
