package gg.modl.backend.voice.service;

import static gg.modl.backend.database.jooq.Tables.VOICE_CLIPS;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.text.StorableText;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.ByteFormatUtil;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.media.capture.CaptureGrant;
import gg.modl.backend.media.capture.CaptureGrants;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.ticket.media.TicketEvidenceService;
import gg.modl.backend.ticket.media.TicketEvidenceService.MediaRef;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceClipService {
    public static final String CONTENT_TYPE = "application/zip";
    public static final String FILE_NAME = "clip.modlvoice";
    private static final String UNNAMED_SERVER = "unknown";

    private final VoiceClipRepository clips;
    private final CaptureGrants captureGrants;
    private final VoiceChatSettingsStore voiceChat;
    private final VoiceExemptionService exemptions;
    private final VoiceStoragePressure storagePressure;
    private final StorageLimitPolicy storageLimitPolicy;
    private final ObjectStorage objectStorage;
    private final TicketEvidenceService ticketEvidence;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public VoiceClipUploadTarget initUpload(Server server, MinecraftCredential credential, VoiceClipUpload upload) {
        if (!voiceChat.versioned().data().evidenceEnabled()) {
            throw VoiceFailures.evidenceDisabled();
        }
        long maxFileSize = storageLimitPolicy.maxUploadBytes(MediaCategory.VOICE);
        if (upload.sizeBytes() <= 0 || upload.sizeBytes() > maxFileSize) {
            throw new ValidationException("A voice clip must be between 1 byte and " + ByteFormatUtil.formatCompact(maxFileSize));
        }
        String requestId = upload.captureRequestId();
        if (credential.isMemberOnly() && requestId == null) {
            throw VoiceFailures.captureRequestInvalid();
        }
        String targetUuid = UuidUtils.normalize(upload.targetUuid());
        if (exemptions.exempt(targetUuid)) {
            throw VoiceFailures.targetExempt();
        }
        String serverName = storable(credential.serverName(upload.serverName()), UNNAMED_SERVER);
        Optional<CaptureGrant> grant = requestId == null ? Optional.empty()
            : captureGrants.claim(MediaKind.VOICE, requestId, serverName, targetUuid);
        if (credential.isMemberOnly() && grant.isEmpty()) {
            throw VoiceFailures.captureRequestInvalid();
        }
        String storageKey = StorageKeyUtils.buildKey(MediaCategory.VOICE, FILE_NAME, null);
        VoiceClip clip = pending(credential, upload, targetUuid, serverName, storageKey, grant);
        UploadTarget target;
        try {
            storagePressure.reserve(server, storageKey, upload.sizeBytes());
            target = presignReserved(storageKey, upload.sizeBytes());
        } catch (RuntimeException e) {
            grant.ifPresent(captureGrants::restore);
            throw e;
        }
        try {
            unitOfWork.write(() -> {
                clips.insert(clip);
                grant.flatMap(CaptureGrant::ticketToAttach)
                    .ifPresent(ticketId -> ticketEvidence.linkRequestedCapture(server, ticketId, new MediaRef(MediaKind.VOICE, clip.id())));
            });
        } catch (RuntimeException e) {
            grant.ifPresent(captureGrants::restore);
            storageLimitPolicy.cancel(storageKey);
            throw e;
        }
        grant.ifPresent(granted -> captureGrants.recordMedia(granted, clip.id()));
        return new VoiceClipUploadTarget(clip.id(), target);
    }

    private VoiceClip pending(MinecraftCredential credential, VoiceClipUpload upload, String targetUuid, String serverName,
                              String storageKey, Optional<CaptureGrant> grant) {
        return VoiceClip.builder()
            .id(UUID.randomUUID().toString())
            .targetUuid(targetUuid)
            .serverName(serverName)
            .mcVersion(CappedText.of(StorableText.strip(upload.mcVersion() == null ? "" : upload.mcVersion()),
                TextLimits.limit(VOICE_CLIPS.MC_VERSION)))
            .fileSize(upload.sizeBytes())
            .durationMs(upload.durationMs())
            .trackCount(upload.trackCount())
            .storageKey(storageKey)
            .status(MediaStatus.PENDING)
            .uploaderKeyId(credential.keyId())
            .uploaderScope(credential.scope())
            .captureRequestId(grant.map(CaptureGrant::requestId).orElse(upload.captureRequestId()))
            .reason(upload.reason())
            .requesterKind(grant.map(CaptureGrant::requesterKind).orElse(CaptureRequesterKind.CORE))
            .requesterId(grant.map(CaptureGrant::requesterId).orElse(null))
            .voicePlugin(upload.voicePlugin())
            .voicePluginVersion(TextLimits.canMatch(VOICE_CLIPS.VOICE_PLUGIN_VERSION, upload.voicePluginVersion())
                ? upload.voicePluginVersion() : null)
            .createdAt(clock.instant())
            .build();
    }

    public Optional<VoiceClip> find(String clipId) {
        return clips.findById(clipId);
    }

    public StoredMediaFile completedFile(String clipId, String revision) {
        return requireRevision(clipId, revision).completedStorageKey()
            .flatMap(objectStorage::stat)
            .map(object -> new StoredMediaFile(objectStorage, object))
            .orElseThrow(() -> fileMissing(clipId, revision));
    }

    private VoiceClip requireRevision(String clipId, String revision) {
        VoiceClip clip = clips.findById(clipId).filter(VoiceClip::isComplete).orElseThrow(VoiceFailures::clipNotFound);
        if (!clip.hasRevision(revision)) {
            throw VoiceFailures.clipChanged();
        }
        return clip;
    }

    private RuntimeException fileMissing(String clipId, String revision) {
        requireRevision(clipId, revision);
        return VoiceFailures.clipNotFound();
    }

    private UploadTarget presignReserved(String storageKey, long fileSize) {
        try {
            return objectStorage.presignUpload(storageKey, CONTENT_TYPE, fileSize);
        } catch (RuntimeException e) {
            storageLimitPolicy.cancel(storageKey);
            throw e;
        }
    }

    private static String storable(@Nullable String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return CappedText.of(StorableText.strip(value), TextLimits.limit(VOICE_CLIPS.SERVER_NAME));
    }
}
