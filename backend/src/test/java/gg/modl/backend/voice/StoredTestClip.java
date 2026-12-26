package gg.modl.backend.voice;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoiceArchives;
import gg.modl.voice.format.VoiceFormatException;
import java.time.Instant;

public final class StoredTestClip {
    private static final Instant NOW = SqlTestDatabase.START;

    private StoredTestClip() {
    }

    public static void insert(SqlTestDatabase database, VoiceClipRepository clips, String id, String storageKey, byte[] archive)
        throws VoiceFormatException {
        ValidatedVoiceClip validated = new ValidatedVoiceClip("a".repeat(64), NOW.minusMillis(2_000), 2_000, 1,
            VoiceArchives.speakersOf(VoiceArchives.scan(archive).manifest()), "Target");
        MediaUploadClaim claim = new MediaUploadClaim(id, NOW.plusSeconds(120));
        database.unitOfWork().write(() -> {
            clips.insert(VoiceClip.builder()
                .id(id)
                .targetUuid(VoiceTestClips.TARGET)
                .serverName("survival")
                .storageKey(storageKey)
                .status(MediaStatus.PENDING)
                .uploaderScope(ServerKeyScope.FULL)
                .reason(VoiceClipReason.REPORT)
                .requesterKind(CaptureRequesterKind.CORE)
                .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
                .createdAt(NOW)
                .build());
            clips.claimUpload(claim, NOW);
            clips.completeUpload(claim, new UploadedFile(storageKey, archive.length), validated);
        });
    }
}
