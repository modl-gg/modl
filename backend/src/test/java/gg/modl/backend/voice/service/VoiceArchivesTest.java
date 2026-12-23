package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.protobuf.Descriptors.FieldDescriptor;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.service.VoiceArchives.RewrittenArchive;
import gg.modl.proto.modl.v1.MutedAttempt;
import gg.modl.proto.modl.v1.VoiceAudience;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.voice.format.ScannedVoiceClip;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class VoiceArchivesTest {
    private static final Set<String> PUBLIC_MANIFEST_FIELDS = Set.of("format_version", "clip_started_at_ms", "duration_ms",
        "sample_rate", "target_uuid", "reason", "voice_plugin", "tracks");
    private static final Set<String> WITHHELD_MANIFEST_FIELDS = Set.of("server_name", "mc_version", "audience", "muted_attempts");
    private static final Set<String> PUBLIC_TRACK_FIELDS = Set.of("index", "speaker_uuid", "speaker_name", "role", "channels",
        "packet_count", "speech_ms", "first_packet_ms", "last_packet_ms", "spans");
    private static final Set<String> PUBLIC_PLUGIN_FIELDS = Set.of("kind");
    private static final Set<String> PUBLIC_SPAN_FIELDS = Set.of("start_ms", "end_ms");

    @Test
    void theTargetOnlyArchiveKeepsOnlyTheTargetTrack() throws IOException {
        RewrittenArchive reduced = VoiceArchives.targetOnly(VoiceTestClips.threeSpeakers());

        VoiceClipManifest manifest = VoiceArchives.scan(reduced.archive()).manifest();
        assertThat(manifest.getTracksList()).singleElement()
            .satisfies(track -> assertThat(track.getSpeakerUuid()).isEqualTo(VoiceTestClips.TARGET));
        assertThat(manifest.getAudienceCount()).isZero();
        assertThat(manifest.getMutedAttemptsCount()).isZero();
        assertThat(reduced.sha256()).isEqualTo(VoiceArchives.sha256(reduced.archive()));
        assertThat(reduced.speakers()).extracting(VoiceClipSpeaker::role).containsExactly(VoiceSpeakerRole.TARGET);
    }

    @Test
    void removingASpeakerKeepsEveryOtherTrackAndRemapsTheirIndexes() throws IOException {
        byte[] source = VoiceTestClips.threeSpeakers();
        ScannedVoiceClip original = VoiceArchives.scan(source);

        RewrittenArchive rewritten = VoiceArchives.without(source, VoiceTestClips.REPORTER).orElseThrow();

        ScannedVoiceClip scanned = VoiceArchives.scan(rewritten.archive());
        VoiceClipManifest manifest = scanned.manifest();
        assertThat(manifest.getTracksList()).extracting(VoiceTrack::getSpeakerUuid)
            .containsExactly(VoiceTestClips.TARGET, VoiceTestClips.BYSTANDER);
        assertThat(manifest.getTracksList()).extracting(VoiceTrack::getIndex).containsExactly(0, 1);
        assertThat(manifest.getAudienceList()).singleElement().satisfies(sample -> {
            assertThat(sample.getSpeakerIndex()).isEqualTo(1);
            assertThat(sample.getListenerTracks()).isEqualTo(0b001);
            assertThat(sample.getOutsideListeners()).isEqualTo(2);
        });
        assertThat(manifest.getMutedAttemptsList()).extracting(MutedAttempt::getSpeakerIndex).containsExactly(1);
        assertThat(trackBytes(source, original, 2)).isEqualTo(trackBytes(rewritten.archive(), scanned, 1));
        assertThat(rewritten.speakers()).extracting(VoiceClipSpeaker::speakerUuid)
            .containsExactly(VoiceTestClips.TARGET, VoiceTestClips.BYSTANDER);
    }

    @Test
    void theTargetTrackAndUnknownSpeakersLeaveTheArchiveAsItIs() throws IOException {
        byte[] source = VoiceTestClips.threeSpeakers();

        assertThat(VoiceArchives.without(source, VoiceTestClips.TARGET)).isEmpty();
        assertThat(VoiceArchives.without(source, "00000000-0000-4000-8000-0000000000ff")).isEmpty();
    }

    @Test
    void severalSpeakersAreRemovedInOneRewriteAndTheTargetIsAlwaysKept() throws IOException {
        RewrittenArchive rewritten = VoiceArchives.withoutAny(VoiceTestClips.threeSpeakers(),
            Set.of(VoiceTestClips.TARGET, VoiceTestClips.REPORTER, VoiceTestClips.BYSTANDER)).orElseThrow();

        assertThat(VoiceArchives.scan(rewritten.archive()).manifest().getTracksList()).extracting(VoiceTrack::getSpeakerUuid)
            .containsExactly(VoiceTestClips.TARGET);
        assertThat(VoiceArchives.withoutAny(VoiceTestClips.threeSpeakers(), Set.of())).isEmpty();
    }

    @Test
    void thePublicShareArchiveCarriesOnlyTheAllowlistedFieldsOfTheTargetTrack() throws IOException {
        RewrittenArchive shared = VoiceArchives.publicShare(VoiceTestClips.threeSpeakers());

        VoiceClipManifest manifest = VoiceArchives.scan(shared.archive()).manifest();
        assertThat(setFields(manifest.getAllFields().keySet())).isSubsetOf(PUBLIC_MANIFEST_FIELDS);
        assertThat(manifest.getTracksList()).singleElement().satisfies(track -> {
            assertThat(track.getSpeakerUuid()).isEqualTo(VoiceTestClips.TARGET);
            assertThat(setFields(track.getAllFields().keySet())).isSubsetOf(PUBLIC_TRACK_FIELDS);
            for (VoiceSpan span : track.getSpansList()) {
                assertThat(setFields(span.getAllFields().keySet())).isSubsetOf(PUBLIC_SPAN_FIELDS);
            }
        });
        assertThat(setFields(manifest.getVoicePlugin().getAllFields().keySet())).isSubsetOf(PUBLIC_PLUGIN_FIELDS);
        assertThat(manifest.getServerName()).isEmpty();
        assertThat(manifest.getMcVersion()).isEmpty();
    }

    @Test
    void everyManifestFieldHasAPublicShareDecision() {
        assertThat(fieldNames(VoiceClipManifest.getDescriptor().getFields()))
            .isEqualTo(union(PUBLIC_MANIFEST_FIELDS, WITHHELD_MANIFEST_FIELDS));
        assertThat(fieldNames(VoiceTrack.getDescriptor().getFields())).isEqualTo(PUBLIC_TRACK_FIELDS);
        assertThat(fieldNames(VoiceSpan.getDescriptor().getFields()))
            .isEqualTo(union(PUBLIC_SPAN_FIELDS, Set.of("whisper", "group_id_hash")));
        assertThat(fieldNames(VoicePlugin.getDescriptor().getFields())).isEqualTo(union(PUBLIC_PLUGIN_FIELDS, Set.of("version")));
        assertThat(fieldNames(VoiceAudience.getDescriptor().getFields()))
            .isEqualTo(Set.of("at_ms", "speaker_index", "listener_tracks", "outside_listeners"));
    }

    private static Set<String> setFields(Set<FieldDescriptor> fields) {
        return fieldNames(List.copyOf(fields));
    }

    private static Set<String> fieldNames(List<FieldDescriptor> fields) {
        return fields.stream().map(FieldDescriptor::getName).collect(Collectors.toSet());
    }

    private static Set<String> union(Set<String> first, Set<String> second) {
        return Stream.concat(first.stream(), second.stream()).collect(Collectors.toSet());
    }

    private static byte[] trackBytes(byte[] archive, ScannedVoiceClip scanned, int index) {
        return Arrays.copyOfRange(archive, scanned.track(index).dataOffset(), scanned.track(index).dataOffset() + scanned.track(index).size());
    }
}
