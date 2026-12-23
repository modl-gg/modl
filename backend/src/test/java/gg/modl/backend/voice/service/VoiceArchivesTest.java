package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.voice.format.ScannedVoiceClip;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class VoiceArchivesTest {

    @Test
    void theTargetOnlyArchiveKeepsOnlyTheTargetTrack() throws IOException {
        VoiceArchives.TargetOnly reduced = VoiceArchives.targetOnly(VoiceTestClips.twoSpeakers());

        ScannedVoiceClip scanned = VoiceArchives.scan(reduced.archive());
        VoiceClipManifest manifest = scanned.manifest();
        assertThat(manifest.getTracksList()).singleElement()
            .satisfies(track -> assertThat(track.getSpeakerUuid()).isEqualTo(VoiceTestClips.TARGET));
        assertThat(manifest.getAudienceCount()).isZero();
        assertThat(reduced.sha256()).isEqualTo(VoiceArchives.sha256(reduced.archive()));
    }
}
