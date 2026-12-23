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
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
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

        MediaFileCheck<ValidatedVoiceClip> check = check(VoiceTestClips.TARGET, archive);

        assertThat(check.problem()).isEmpty();
        ValidatedVoiceClip validated = check.value().orElseThrow();
        assertThat(validated.sha256()).isEqualTo(VoiceArchives.sha256(archive));
        assertThat(validated.speakers()).extracting(speaker -> speaker.role())
            .containsExactly(VoiceSpeakerRole.TARGET, VoiceSpeakerRole.REPORTER);
        assertThat(validated.speakers().get(1).speakerUuid()).isEqualTo(VoiceTestClips.REPORTER);
        assertThat(validated.targetName()).isEqualTo("Target");
    }

    @Test
    void bytesThatAreNotAnArchiveAreRefused() throws IOException {
        assertThat(check(VoiceTestClips.TARGET, "not a clip".getBytes(StandardCharsets.UTF_8)).problem()).isPresent();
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

        assertThat(check(VoiceTestClips.TARGET, out.toByteArray()).problem()).isPresent();
    }

    @Test
    void aClipWithTrailingBytesIsRefused() throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();
        byte[] padded = new byte[archive.length + 22];
        System.arraycopy(archive, 0, padded, 0, archive.length);

        assertThat(check(VoiceTestClips.TARGET, padded).problem()).isPresent();
    }

    @Test
    void aClipOfAnotherPlayerIsRefused() throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();

        assertThat(check("00000000-0000-4000-8000-000000000009", archive).problem()).contains("the clip is of another player");
    }

    @Test
    void aClipOfAnExemptPlayerIsRefused() throws IOException {
        when(exemptions.exempt(VoiceTestClips.TARGET)).thenReturn(true);

        MediaFileCheck<ValidatedVoiceClip> check = check(VoiceTestClips.TARGET, VoiceTestClips.twoSpeakers());

        assertThat(check.value()).isEmpty();
        assertThat(check.refusal()).contains(MediaFileCheck.Refusal.TARGET_EXEMPT);
        assertThat(check.refusal().orElseThrow().outcome()).isEqualTo(MediaConfirmation.TARGET_EXEMPT);
    }

    @Test
    void aClipWithMoreOtherSpeakersThanTheLimitIsRefusedAsInvalid() throws IOException {
        limitContextSpeakersTo(1);

        assertThat(check(VoiceTestClips.TARGET, VoiceTestClips.threeSpeakers()).value()).isPresent();
        MediaFileCheck<ValidatedVoiceClip> check = check(VoiceTestClips.TARGET, VoiceTestClips.twoBystanders());
        assertThat(check.refusal()).contains(MediaFileCheck.Refusal.FILE_INVALID);

        limitContextSpeakersTo(2);
        assertThat(check(VoiceTestClips.TARGET, VoiceTestClips.twoBystanders()).value()).isPresent();
    }

    private void limitContextSpeakersTo(int limit) {
        VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;
        when(voiceChat.versioned()).thenReturn(new VersionedSettings<>(new VoiceChatSettings(defaults.voiceMutes(),
            defaults.evidenceEnabled(), defaults.bufferEveryone(), defaults.windowSeconds(), defaults.contextSpeakers(), limit,
            defaults.memoryShareMb(), defaults.clipSeconds(), "", null, null), 1L, Instant.EPOCH));
    }

    @Test
    void aFileShorterThanItsDeclaredSizeIsRefused() throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();
        MediaFileCheck<ValidatedVoiceClip> check = validator.check(upload(VoiceTestClips.TARGET),
            new ByteArrayInputStream(archive), archive.length + 1L);

        assertThat(check.problem()).isPresent();
    }

    private MediaFileCheck<ValidatedVoiceClip> check(String target, byte[] data) throws IOException {
        return validator.check(upload(target), new ByteArrayInputStream(data), data.length);
    }

    private static VoiceClip upload(String target) {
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
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(Instant.EPOCH)
            .build();
    }
}
