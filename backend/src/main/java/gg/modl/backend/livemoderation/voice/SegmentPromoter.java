package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.database.jooq.Tables.VOICE_CLIPS;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.text.StorableText;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.ingest.KeptClips;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.media.upload.MediaConfirmation;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.transcription.job.SpeechTranscript;
import gg.modl.backend.transcription.transcript.VoiceTranscriptRepository;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoiceArchives;
import gg.modl.backend.voice.service.VoiceArchives.RewrittenArchive;
import gg.modl.backend.voice.service.VoiceClipConfirmationService;
import gg.modl.backend.voice.service.VoiceClipService;
import gg.modl.backend.voice.service.VoiceStoragePressure;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipFormat;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SegmentPromoter implements KeptClips {
    static final int CONFIRM_ATTEMPTS = 5;
    static final Duration CONFIRM_RETRY = Duration.ofSeconds(1);
    private static final int TARGET_TRACK = 0;

    private final VoiceClipRepository clips;
    private final VoiceTranscriptRepository transcripts;
    private final VoiceStoragePressure storagePressure;
    private final StorageLimitPolicy storageLimits;
    private final ObjectStorage storage;
    private final VoiceClipConfirmationService confirmations;
    private final MediaDeletionService deletion;
    private final InstanceContext instance;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    Optional<String> promote(LiveSegment segment, Speaker speaker, SpeechTranscript transcript) {
        try {
            return keep(segment, speaker, transcript);
        } catch (RuntimeException failed) {
            log.warn("A flagged voice segment could not be kept as a clip", failed);
            return Optional.empty();
        }
    }

    @Override
    public void discard(List<String> clipIds) {
        try {
            deletion.deleteUnheld(instance.instance(), MediaKind.VOICE, clipIds);
        } catch (RuntimeException failed) {
            log.warn("{} voice clips without an episode could not be removed", clipIds.size(), failed);
        }
    }

    private Optional<String> keep(LiveSegment segment, Speaker speaker, SpeechTranscript transcript) {
        RewrittenArchive archive;
        try {
            archive = VoiceArchives.ofTrack(manifest(segment, speaker), segment.oggOpus().toByteArray());
        } catch (IOException invalid) {
            log.warn("A flagged voice segment could not be written as a clip", invalid);
            return Optional.empty();
        }
        Server server = instance.instance();
        String storageKey = StorageKeyUtils.buildKey(MediaCategory.VOICE, VoiceClipService.FILE_NAME, null);
        VoiceClip clip = clipOf(segment, archive, storageKey);
        try {
            storagePressure.reserve(server, storageKey, archive.size());
        } catch (StorageLimitExceededException full) {
            log.warn("A flagged voice segment was not kept because the storage is full");
            return Optional.empty();
        }
        try {
            unitOfWork.write(() -> clips.insert(clip));
            storage.write(storageKey, archive.open(), archive.size(), VoiceClipService.CONTENT_TYPE);
        } catch (RuntimeException failed) {
            storageLimits.cancel(storageKey);
            throw failed;
        }
        MediaConfirmation confirmation = confirm(server, clip.id(), Optional.ofNullable(segment.uploaderKeyId()));
        if (confirmation != MediaConfirmation.CONFIRMED) {
            log.info("A flagged voice segment was not kept as a clip: {}", confirmation);
            return Optional.empty();
        }
        saveTranscript(server, clip.id(), transcript);
        return Optional.of(clip.id());
    }

    private void saveTranscript(Server server, String clipId, SpeechTranscript transcript) {
        try {
            unitOfWork.write(() -> transcripts.save(transcript.onClip(clipId, TARGET_TRACK, true, clock.instant())));
        } catch (RuntimeException failed) {
            removeClip(server, clipId, failed);
            throw failed;
        }
    }

    private void removeClip(Server server, String clipId, RuntimeException cause) {
        try {
            deletion.delete(server, MediaKind.VOICE, List.of(clipId));
        } catch (RuntimeException notRemoved) {
            cause.addSuppressed(notRemoved);
        }
    }

    private MediaConfirmation confirm(Server server, String clipId, Optional<String> uploaderKeyId) {
        MediaConfirmation confirmation = confirmations.confirm(server, clipId, uploaderKeyId);
        for (int attempt = 1; attempt < CONFIRM_ATTEMPTS && confirmation == MediaConfirmation.TRY_AGAIN; attempt++) {
            try {
                Thread.sleep(CONFIRM_RETRY);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return confirmation;
            }
            confirmation = confirmations.confirm(server, clipId, uploaderKeyId);
        }
        return confirmation;
    }

    private VoiceClip clipOf(LiveSegment segment, RewrittenArchive archive, String storageKey) {
        String pluginVersion = segment.plugin().getVersion();
        return VoiceClip.builder()
            .id(UUID.randomUUID().toString())
            .targetUuid(segment.speakerUuid())
            .serverName(segment.serverName())
            .mcVersion(CappedText.of(StorableText.strip(segment.minecraftVersion()), TextLimits.limit(VOICE_CLIPS.MC_VERSION)))
            .fileSize(archive.size())
            .durationMs(segment.durationMs())
            .trackCount(1)
            .storageKey(storageKey)
            .status(MediaStatus.PENDING)
            .uploaderKeyId(segment.uploaderKeyId())
            .uploaderScope(segment.uploaderScope())
            .reason(VoiceClipReason.LIVE_FLAG)
            .requesterKind(CaptureRequesterKind.BACKEND)
            .voicePlugin(VoiceArchives.pluginOf(segment.plugin().getKind()).orElseThrow())
            .voicePluginVersion(TextLimits.canMatch(VOICE_CLIPS.VOICE_PLUGIN_VERSION, pluginVersion) ? pluginVersion : null)
            .createdAt(clock.instant())
            .build();
    }

    private static VoiceClipManifest manifest(LiveSegment segment, Speaker speaker) {
        List<TimeSpan> spans = segment.spans();
        VoiceTrack.Builder track = VoiceTrack.newBuilder()
            .setIndex(TARGET_TRACK)
            .setSpeakerUuid(segment.speakerUuid())
            .setSpeakerName(speaker.username())
            .setRole(VoiceTrackRole.VOICE_TRACK_ROLE_TARGET)
            .setChannels(segment.track().channels())
            .setPacketCount(segment.track().packets())
            .setSpeechMs(Math.toIntExact(segment.speechMs()))
            .setFirstPacketMs(Math.toIntExact(spans.getFirst().startMs()))
            .setLastPacketMs(Math.toIntExact(spans.getLast().endMs()));
        spans.forEach(span -> track.addSpans(VoiceSpan.newBuilder()
            .setStartMs(Math.toIntExact(span.startMs()))
            .setEndMs(Math.toIntExact(span.endMs()))));
        return VoiceClipManifest.newBuilder()
            .setFormatVersion(VoiceClipFormat.FORMAT_VERSION)
            .setClipStartedAtMs(segment.startedAt().toEpochMilli())
            .setDurationMs(segment.durationMs())
            .setSampleRate(VoiceClipFormat.SAMPLE_RATE)
            .setTargetUuid(segment.speakerUuid())
            .setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_LIVE_FLAG)
            .setServerName(segment.serverName())
            .setMcVersion(segment.minecraftVersion())
            .setVoicePlugin(segment.plugin())
            .addTracks(track)
            .build();
    }
}
