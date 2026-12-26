package gg.modl.backend.replay.service;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.StorableText;
import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.util.ByteFormatUtil;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.data.ReplayLabel;
import gg.modl.backend.replay.dto.InitReplayUploadResponse;
import gg.modl.backend.replay.dto.PanelReplayView;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.replay.util.ReplayReferenceUtil;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.storage.service.StorageKeyUtils;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReplayService {
    public static final String REPLAY_FILE_NAME = "replay.modlreplay";
    public static final String CONTENT_TYPE = "application/octet-stream";

    private final ReplayRepository replayRepository;
    private final ObjectStorage objectStorage;
    private final StorageLimitPolicy storageLimitPolicy;
    private final PanelActionAuditor auditor;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public InitReplayUploadResponse initUpload(
        Server server,
        String mcVersion,
        long fileSize,
        @Nullable String targetUuid,
        @Nullable String targetName
    ) {
        long maxFileSize = storageLimitPolicy.maxUploadBytes(MediaCategory.REPLAY);
        if (fileSize <= 0 || fileSize > maxFileSize) {
            throw new ValidationException("Replay size must be between 1 byte and " + ByteFormatUtil.formatCompact(maxFileSize));
        }

        String normalizedTargetUuid = ReplayReferenceUtil.validUuidIfPresent(targetUuid);
        String normalizedTargetName = normalizeTargetName(targetName);
        String storableMcVersion = storableMcVersion(mcVersion);

        String replayId = UUID.randomUUID().toString();
        String storageKey = StorageKeyUtils.buildKey(MediaCategory.REPLAY, REPLAY_FILE_NAME, null);
        ReplayDocument doc = new ReplayDocument();
        doc.setId(replayId);
        doc.setMcVersion(storableMcVersion);
        doc.setTargetUuid(normalizedTargetUuid);
        doc.setTargetName(normalizedTargetName);
        doc.setFileSize(fileSize);
        doc.setStorageKey(storageKey);
        doc.setStatus(MediaStatus.PENDING);
        doc.setCreatedAt(clock.instant());

        storageLimitPolicy.reserve(storageKey, fileSize, storageLimitPolicy.uploadDeadline());
        try {
            UploadTarget target = objectStorage.presignUpload(storageKey, CONTENT_TYPE, fileSize);
            unitOfWork.write(() -> replayRepository.insert(doc));
            return new InitReplayUploadResponse(replayId, target.url(), target.method(), target.headers());
        } catch (RuntimeException e) {
            storageLimitPolicy.cancel(storageKey);
            throw e;
        }
    }

    public boolean submitLabels(Server server, @Nullable String actorEmail, String replayId, List<ReplayLabel> labels) {
        if (!TextLimits.canMatch(REPLAYS.ID, replayId)) {
            return false;
        }
        return unitOfWork.write(() -> {
            Optional<ReplayDocument> replay = replayRepository.findById(replayId)
                .filter(stored -> stored.getStatus() == MediaStatus.COMPLETE);
            if (replay.isEmpty() || !replayRepository.saveLabels(replayId, labels)) {
                return false;
            }
            auditor.recordModerationAction(server, actorEmail, "Labelled the replay of " + targetOf(replay.get()));
            return true;
        });
    }

    private static String targetOf(ReplayDocument replay) {
        String name = replay.getTargetName();
        if (name != null && !name.isBlank()) {
            return name;
        }
        String uuid = replay.getTargetUuid();
        return uuid == null || uuid.isBlank() ? replay.getId() : uuid;
    }

    public Optional<PanelReplayView> getPanelReplay(String replayId) {
        if (!TextLimits.canMatch(REPLAYS.ID, replayId)) return Optional.empty();
        return replayRepository.findById(replayId)
            .filter(ReplayDocument::isViewable)
            .map(doc -> new PanelReplayView(
                doc.getId(),
                doc.getMcVersion(),
                doc.getStatus(),
                doc.getFileSize(),
                doc.getCreatedAt().toEpochMilli(),
                doc.getTargetUuid(),
                doc.getTargetName(),
                Objects.requireNonNullElse(doc.getLabels(), List.of()),
                doc.completedStorageKey().map(key -> panelFileUrl(doc.getId())).orElse(null),
                doc.getFormatVersion()
            ));
    }

    public Optional<StoredMediaFile> completedFile(String replayId) {
        if (!TextLimits.canMatch(REPLAYS.ID, replayId)) return Optional.empty();
        return replayRepository.findById(replayId)
            .flatMap(ReplayDocument::completedStorageKey)
            .flatMap(objectStorage::stat)
            .map(object -> new StoredMediaFile(objectStorage, object));
    }

    public static String panelFileUrl(String replayId) {
        return RESTMappingV1.PANEL_REPLAYS + "/" + replayId + "/file";
    }

    private static String storableMcVersion(String value) {
        return CappedText.of(StorableText.strip(value), TextLimits.limit(REPLAYS.MC_VERSION));
    }

    private @Nullable String normalizeTargetName(@Nullable String value) {
        String normalized = ReplayReferenceUtil.normalize(value);
        if (normalized == null) {
            return null;
        }
        if (normalized.length() > RequestValidationLimits.LOG_USERNAME_MAX_LENGTH) {
            throw new ValidationException("Target name is too long");
        }
        return normalized;
    }
}
