package gg.modl.backend.replay.service;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.upload.ClaimedUploadConfirmer;
import gg.modl.backend.media.upload.ClaimedUploads;
import gg.modl.backend.media.upload.MediaConfirmation;
import gg.modl.backend.media.upload.MediaFileCheck;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.MediaValidationGate;
import gg.modl.backend.media.upload.PendingUpload;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageMetadataService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class ReplayConfirmationService {
    static final Duration VALIDATION_LEASE = ClaimedUploadConfirmer.VALIDATION_LEASE;
    private static final String REPLAY_CONTENT_TYPE = "application/octet-stream";

    private final ClaimedUploadConfirmer<ReplayUpload, Integer> confirmer;

    public ReplayConfirmationService(ReplayRepository replayRepository, ObjectStorage objectStorage, StorageLimitPolicy storageLimitPolicy,
                                     StorageMetadataService storageMetadataService, StorageDeletionService storageDeletionService,
                                     ReplayFileValidator fileValidator, MediaValidationGate validationGate, UnitOfWork unitOfWork,
                                     Clock clock) {
        this.confirmer = ClaimedUploadConfirmer.<ReplayUpload, Integer>builder()
            .label("Replay")
            .contentType(REPLAY_CONTENT_TYPE)
            .uploads(new ReplayUploads(replayRepository))
            .validator((upload, file, size) -> toCheck(fileValidator.check(file)))
            .objectStorage(objectStorage)
            .storageLimitPolicy(storageLimitPolicy)
            .storageMetadataService(storageMetadataService)
            .storageDeletionService(storageDeletionService)
            .validationGate(validationGate)
            .unitOfWork(unitOfWork)
            .clock(clock)
            .build();
    }

    public MediaConfirmation confirmUpload(Server server, String replayId) {
        if (!TextLimits.canMatch(REPLAYS.ID, replayId)) {
            return MediaConfirmation.NOT_FOUND;
        }
        return confirmer.confirm(server, replayId);
    }

    private static MediaFileCheck<Integer> toCheck(ReplayFileCheck check) {
        String problem = check.problem();
        return problem == null ? MediaFileCheck.valid(check.formatVersion()) : MediaFileCheck.invalid(problem);
    }

    record ReplayUpload(String mediaId, MediaStatus status, @Nullable String storageKey) implements PendingUpload {
        static ReplayUpload of(ReplayDocument replay) {
            return new ReplayUpload(replay.getId(), MediaStatus.fromId(replay.getStatus()).orElse(MediaStatus.FAILED),
                replay.getStorageKey());
        }
    }

    private record ReplayUploads(ReplayRepository replays) implements ClaimedUploads<ReplayUpload, Integer> {
        @Override
        public Optional<ReplayUpload> find(String mediaId) {
            return replays.findById(mediaId).map(ReplayUpload::of);
        }

        @Override
        public boolean claim(MediaUploadClaim claim, Instant now) {
            return replays.claimUpload(claim, now);
        }

        @Override
        public boolean hold(MediaUploadClaim claim) {
            return replays.holdClaim(claim);
        }

        @Override
        public boolean complete(MediaUploadClaim claim, UploadedFile file, Integer formatVersion) {
            return replays.completeUpload(claim, file, formatVersion);
        }

        @Override
        public boolean fail(MediaUploadClaim claim) {
            return replays.failUpload(claim);
        }

        @Override
        public boolean release(MediaUploadClaim claim) {
            return replays.releaseUpload(claim);
        }
    }
}
