package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.upload.MediaConfirmation;
import gg.modl.backend.media.upload.MediaFileCheck;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import gg.modl.backend.voice.settings.VoiceContextSpeakers;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceClipFileValidatorTest {
    private final VoicePlayerNames names = names();
    private final VoiceExemptionService exemptions = mock(VoiceExemptionService.class);
    private final VoiceChatSettingsStore voiceChat = mock(VoiceChatSettingsStore.class);
    private final VoiceClipFileValidator validator = new VoiceClipFileValidator(names, exemptions, voiceChat);

    @BeforeEach
    void contextSpeakerLimit() {
        limitContextSpeakersTo(VoiceChatSettings.DEFAULTS.maxContextSpeakers());
    }

    private static VoicePlayerNames names() {
        VoicePlayerNames names = mock(VoicePlayerNames.class);
        when(names.namesOf(anyCollection())).thenReturn(Map.of(VoiceTestClips.TARGET, "Target"));
        return names;
    }

    @Test
    void aWellFormedClipOfTheTargetIsAcceptedWithItsSpeakers() throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();

        ValidatedVoiceClip validated = valid(check(VoiceTestClips.TARGET, archive));

        assertThat(validated.sha256()).isEqualTo(VoiceArchives.sha256(archive));
        assertThat(validated.speakers()).extracting(VoiceClipSpeaker::role)
            .containsExactly(VoiceSpeakerRole.TARGET, VoiceSpeakerRole.REPORTER);
        assertThat(validated.speakers().get(1).speakerUuid()).isEqualTo(VoiceTestClips.REPORTER);
        assertThat(validated.targetName()).isEqualTo("Target");
    }

    @Test
    void theClipStartOfTheServerIsKeptWhileItIsPlausible() throws IOException {
        Instant clipEnd = VoiceTestClips.STARTED_AT.plusMillis(manifestDuration());

        assertThat(startOfClipUploadedAt(clipEnd)).isEqualTo(VoiceTestClips.STARTED_AT);
        assertThat(startOfClipUploadedAt(clipEnd.plusSeconds(20))).isEqualTo(VoiceTestClips.STARTED_AT);
        assertThat(startOfClipUploadedAt(clipEnd.plus(VoiceClipFileValidator.MAX_UPLOAD_DELAY))).isEqualTo(VoiceTestClips.STARTED_AT);
    }

    @Test
    void aClipStartFromAWrongServerClockIsReplacedByTheUploadTime() throws IOException {
        Instant clipEnd = VoiceTestClips.STARTED_AT.plusMillis(manifestDuration());
        Instant ahead = clipEnd.minusSeconds(3_600);
        Instant behind = clipEnd.plus(VoiceClipFileValidator.MAX_UPLOAD_DELAY).plusMillis(1);

        assertThat(startOfClipUploadedAt(ahead)).isEqualTo(ahead.minusMillis(manifestDuration()));
        assertThat(startOfClipUploadedAt(behind)).isEqualTo(behind.minusMillis(manifestDuration()));
    }

    private Instant startOfClipUploadedAt(Instant uploadedAt) throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();
        return valid(validator.check(upload(VoiceTestClips.TARGET).toBuilder().createdAt(uploadedAt).build(), stream(archive), archive.length))
            .startedAt();
    }

    private static int manifestDuration() throws IOException {
        return VoiceArchives.scan(VoiceTestClips.twoSpeakers()).manifest().getDurationMs();
    }

    @Test
    void bytesThatAreNotAnArchiveAreRefused() throws IOException {
        assertInvalid(check(VoiceTestClips.TARGET, "not a clip".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void anOrdinaryZipNamedLikeAClipIsRefused() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("clip.binpb"));
            zip.write(new byte[] {8, 1});
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("tracks/0.opus"));
            zip.write("OggS".getBytes(StandardCharsets.US_ASCII));
            zip.closeEntry();
        }

        assertInvalid(check(VoiceTestClips.TARGET, out.toByteArray()));
    }

    @Test
    void aClipWithTrailingBytesIsRefused() throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();
        byte[] padded = new byte[archive.length + 22];
        System.arraycopy(archive, 0, padded, 0, archive.length);

        assertInvalid(check(VoiceTestClips.TARGET, padded));
    }

    @Test
    void aClipOfAnotherPlayerIsRefused() throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();

        assertThat(assertInvalid(check("00000000-0000-4000-8000-000000000009", archive)).problem()).isEqualTo("the clip is of another player");
    }

    @Test
    void aClipOfAnExemptPlayerIsRefused() throws IOException {
        when(exemptions.exempt(VoiceTestClips.TARGET)).thenReturn(true);

        MediaFileCheck<ValidatedVoiceClip> check = check(VoiceTestClips.TARGET, VoiceTestClips.twoSpeakers());

        assertThat(check).isInstanceOfSatisfying(MediaFileCheck.Refused.class, refused -> {
            assertThat(refused.refusal()).isEqualTo(MediaFileCheck.Refusal.TARGET_EXEMPT);
            assertThat(refused.refusal().outcome()).isEqualTo(MediaConfirmation.TARGET_EXEMPT);
        });
    }

    @Test
    void bystandersCarriedAsReporterTracksAreRefusedByTheFormat() throws IOException {
        limitContextSpeakersTo(1);

        assertThat(assertInvalid(check(VoiceTestClips.TARGET, VoiceTestClips.bystandersAsReporters())).problem())
            .isEqualTo("INVALID_REPORTER_TRACKS");
    }

    @Test
    void aReporterTrackOnAStaffClipIsRefusedByTheFormat() throws IOException {
        assertThat(assertInvalid(validator.check(upload(VoiceTestClips.TARGET, VoiceClipReason.STAFF),
            stream(VoiceTestClips.staffWithReporterTrack()), VoiceTestClips.staffWithReporterTrack().length)).problem())
            .isEqualTo("INVALID_REPORTER_TRACKS");
    }

    @Test
    void aClipWhoseReasonDiffersFromItsUploadIsRefused() throws IOException {
        byte[] report = VoiceTestClips.twoSpeakers();
        byte[] staff = VoiceTestClips.staffTargetOnly();

        assertThat(assertInvalid(validator.check(upload(VoiceTestClips.TARGET, VoiceClipReason.STAFF), stream(report), report.length))
            .problem()).isEqualTo("the clip reason differs from its upload");
        assertInvalid(validator.check(upload(VoiceTestClips.TARGET, VoiceClipReason.REPORT), stream(staff), staff.length));
        valid(validator.check(upload(VoiceTestClips.TARGET, VoiceClipReason.STAFF), stream(staff), staff.length));
    }

    @Test
    void oneOtherSpeakerWithAMonoAndAStereoTrackCountsOnce() throws IOException {
        limitContextSpeakersTo(1);
        byte[] archive = VoiceTestClips.bystanderInMonoAndStereo();

        ValidatedVoiceClip validated = valid(check(VoiceTestClips.TARGET, archive));

        assertThat(validated.sha256()).isEqualTo(VoiceArchives.sha256(archive));
        assertThat(validated.speakers()).extracting(VoiceClipSpeaker::speakerUuid)
            .containsExactly(VoiceTestClips.TARGET, VoiceTestClips.REPORTER, VoiceTestClips.BYSTANDER, VoiceTestClips.BYSTANDER);
    }

    @Test
    void otherSpeakersBeyondTheLimitAreDroppedQuietestFirst() throws IOException {
        limitContextSpeakersTo(1);

        MediaFileCheck.Rewritten<ValidatedVoiceClip> rewritten = rewritten(check(VoiceTestClips.TARGET, VoiceTestClips.quietAndLoudBystanders()));

        assertThat(rewritten.value().speakers()).extracting(VoiceClipSpeaker::speakerUuid)
            .containsExactly(VoiceTestClips.TARGET, VoiceTestClips.REPORTER, VoiceTestClips.SECOND_BYSTANDER);
        byte[] file = rewritten.open().readAllBytes();
        assertThat(rewritten.size()).isEqualTo(file.length);
        assertThat(rewritten.value().sha256()).isEqualTo(VoiceArchives.sha256(file));
        VoiceClipManifest manifest = VoiceArchives.scan(file).manifest();
        assertThat(manifest.getTracksCount()).isEqualTo(3);
        assertThat(manifest.getAudience(0).getSpeakerIndex()).isEqualTo(2);
        assertThat(manifest.getAudience(0).getListenerTracks()).isEqualTo(0b111);

        limitContextSpeakersTo(2);
        valid(check(VoiceTestClips.TARGET, VoiceTestClips.quietAndLoudBystanders()));
    }

    @Test
    void anExemptReporterOrOtherSpeakerIsRemovedBeforeTheClipIsRecorded() throws IOException {
        when(exemptions.exemptAmong(anyCollection())).thenReturn(Set.of(VoiceTestClips.REPORTER));

        MediaFileCheck.Rewritten<ValidatedVoiceClip> rewritten = rewritten(check(VoiceTestClips.TARGET, VoiceTestClips.threeSpeakers()));

        assertThat(rewritten.value().speakers()).extracting(VoiceClipSpeaker::speakerUuid)
            .containsExactly(VoiceTestClips.TARGET, VoiceTestClips.BYSTANDER);
        assertThat(VoiceArchives.scan(rewritten.open().readAllBytes()).manifest().getTracksList())
            .extracting(track -> track.getSpeakerUuid())
            .containsExactly(VoiceTestClips.TARGET, VoiceTestClips.BYSTANDER);
    }

    @Test
    void aStaffCaptureKeepsOnlyTheCapturedPlayerWhileStaffCapturesAreTargetOnly() throws IOException {
        byte[] archive = VoiceTestClips.staffWithBystander();
        settings(VoiceContextSpeakers.TARGET_ONLY, VoiceChatSettings.DEFAULTS.maxContextSpeakers());

        MediaFileCheck.Rewritten<ValidatedVoiceClip> rewritten = rewritten(validator.check(upload(VoiceTestClips.TARGET,
            VoiceClipReason.STAFF), stream(archive), archive.length));

        assertThat(rewritten.value().speakers()).extracting(VoiceClipSpeaker::speakerUuid).containsExactly(VoiceTestClips.TARGET);
        assertThat(VoiceArchives.scan(rewritten.open().readAllBytes()).manifest().getTracksList())
            .extracting(track -> track.getSpeakerUuid())
            .containsExactly(VoiceTestClips.TARGET);

        settings(VoiceContextSpeakers.TARGET_AND_CONVERSATION, VoiceChatSettings.DEFAULTS.maxContextSpeakers());
        valid(validator.check(upload(VoiceTestClips.TARGET, VoiceClipReason.STAFF), stream(archive), archive.length));
    }

    @Test
    void aTargetOnlyStaffSettingLeavesTheContextOfReportsAlone() throws IOException {
        settings(VoiceContextSpeakers.TARGET_ONLY, VoiceChatSettings.DEFAULTS.maxContextSpeakers());

        valid(check(VoiceTestClips.TARGET, VoiceTestClips.threeSpeakers()));
    }

    private void limitContextSpeakersTo(int limit) {
        settings(VoiceChatSettings.DEFAULTS.contextSpeakers(), limit);
    }

    private void settings(VoiceContextSpeakers contextSpeakers, int limit) {
        VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;
        when(voiceChat.versioned()).thenReturn(new VersionedSettings<>(new VoiceChatSettings(defaults.voiceMutes(),
            defaults.evidenceEnabled(), defaults.bufferEveryone(), defaults.windowSeconds(), contextSpeakers, limit,
            defaults.memoryShareMb(), defaults.clipSeconds(), "", null, null), 1L, Instant.EPOCH));
    }

    @Test
    void aFileShorterThanItsDeclaredSizeIsRefused() throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();

        assertInvalid(validator.check(upload(VoiceTestClips.TARGET), stream(archive), archive.length + 1L));
    }

    private static ValidatedVoiceClip valid(MediaFileCheck<ValidatedVoiceClip> check) {
        assertThat(check).isInstanceOf(MediaFileCheck.Valid.class);
        return ((MediaFileCheck.Valid<ValidatedVoiceClip>) check).value();
    }

    private static MediaFileCheck.Rewritten<ValidatedVoiceClip> rewritten(MediaFileCheck<ValidatedVoiceClip> check) {
        assertThat(check).isInstanceOf(MediaFileCheck.Rewritten.class);
        return (MediaFileCheck.Rewritten<ValidatedVoiceClip>) check;
    }

    private static MediaFileCheck.Refused<ValidatedVoiceClip> assertInvalid(MediaFileCheck<ValidatedVoiceClip> check) {
        assertThat(check).isInstanceOf(MediaFileCheck.Refused.class);
        MediaFileCheck.Refused<ValidatedVoiceClip> refused = (MediaFileCheck.Refused<ValidatedVoiceClip>) check;
        assertThat(refused.refusal()).isEqualTo(MediaFileCheck.Refusal.FILE_INVALID);
        return refused;
    }

    private static ByteArrayInputStream stream(byte[] data) {
        return new ByteArrayInputStream(data);
    }

    private MediaFileCheck<ValidatedVoiceClip> check(String target, byte[] data) throws IOException {
        return validator.check(upload(target), stream(data), data.length);
    }

    private static VoiceClip upload(String target) {
        return upload(target, VoiceClipReason.REPORT);
    }

    private static VoiceClip upload(String target, VoiceClipReason reason) {
        return VoiceClip.builder()
            .id("clip")
            .targetUuid(target)
            .serverName("survival")
            .fileSize(1)
            .durationMs(2_000)
            .trackCount(2)
            .storageKey("modl_instance/voice-clips/clip.modlvoice")
            .status(MediaStatus.PENDING)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(reason)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(Instant.EPOCH)
            .build();
    }
}
