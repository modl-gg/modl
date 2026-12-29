package gg.modl.backend.media.upload;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.storage.service.UploadConfirmation;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

@Slf4j
public final class ClaimedUploadConfirmer<U extends PendingUpload, V> {
    public static final Duration VALIDATION_LEASE = Duration.ofMinutes(2);

    private final String label;
    private final String contentType;
    private final ClaimedUploads<U, V> uploads;
    private final MediaFileValidator<U, V> validator;
    private final ObjectStorage objectStorage;
    private final StorageLimitPolicy storageLimitPolicy;
    private final StorageMetadataService storageMetadataService;
    private final StorageDeletionService storageDeletionService;
    private final MediaValidationGate validationGate;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    @Builder
    private ClaimedUploadConfirmer(String label, String contentType, ClaimedUploads<U, V> uploads,
                                   MediaFileValidator<U, V> validator, ObjectStorage objectStorage,
                                   StorageLimitPolicy storageLimitPolicy, StorageMetadataService storageMetadataService, StorageDeletionService storageDeletionService,
                                   MediaValidationGate validationGate, UnitOfWork unitOfWork, Clock clock) {
        this.label = label;
        this.contentType = contentType;
        this.uploads = uploads;
        this.validator = validator;
        this.objectStorage = objectStorage;
        this.storageLimitPolicy = storageLimitPolicy;
        this.storageMetadataService = storageMetadataService;
        this.storageDeletionService = storageDeletionService;
        this.validationGate = validationGate;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    public MediaConfirmation confirm(Server server, String mediaId) {
        Optional<U> existing = uploads.find(mediaId);
        if (existing.isEmpty()) {
            return MediaConfirmation.NOT_FOUND;
        }
        U upload = existing.get();
        Optional<MediaConfirmation> settled = settledOutcome(upload);
        if (settled.isPresent()) {
            return settled.get();
        }
        Optional<MediaValidationGate.Permit> permit = validationGate.tryEnter();
        if (permit.isEmpty()) {
            return MediaConfirmation.TRY_AGAIN;
        }
        try {
            return claimAndValidate(server, upload);
        } finally {
            permit.get().close();
        }
    }

    private MediaConfirmation claimAndValidate(Server server, U upload) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        MediaUploadClaim claim = new MediaUploadClaim(upload.mediaId(), now.plus(VALIDATION_LEASE));
        if (!unitOfWork.write(() -> uploads.claim(claim, now))) {
            return uploads.find(upload.mediaId())
                .map(current -> settledOutcome(current).orElse(MediaConfirmation.TRY_AGAIN))
                .orElse(MediaConfirmation.NOT_FOUND);
        }
        return validateClaimed(server, claim, upload);
    }

    private MediaConfirmation validateClaimed(Server server, MediaUploadClaim claim, U upload) {
        String storageKey = upload.storageKey();
        Optional<StoredObject> stored;
        try {
            stored = storageKey == null ? Optional.empty() : objectStorage.stat(storageKey);
        } catch (RuntimeException e) {
            return retryLater(claim, e);
        }
        if (stored.isEmpty()) {
            log.warn("{} {} upload not found in storage", label, claim.mediaId());
            return discard(server, claim, null, MediaConfirmation.UPLOAD_MISSING);
        }
        StoredObject object = stored.get();
        MediaFileCheck<V> check;
        try {
            check = validate(upload, object);
        } catch (IOException | RuntimeException e) {
            return retryLater(claim, e);
        }
        return switch (check) {
            case MediaFileCheck.Refused<V> refused -> {
                logRefusal(claim, refused);
                yield discard(server, claim, object.key(), refused.refusal().outcome());
            }
            case MediaFileCheck.Valid<V> valid -> complete(server, claim, new UploadedFile(object.key(), object.size()), valid.value());
            case MediaFileCheck.Rewritten<V> rewritten -> completeRewritten(server, claim, object.key(), rewritten);
        };
    }

    private MediaConfirmation complete(Server server, MediaUploadClaim claim, UploadedFile file, V validated) {
        Recorded recorded = unitOfWork.write(() -> record(server, claim, file, validated));
        return settle(server, claim, file.storageKey(), recorded);
    }

    private MediaConfirmation settle(Server server, MediaUploadClaim claim, String uploadKey, Recorded recorded) {
        return switch (recorded) {
            case COMPLETED -> {
                log.debug("{} {} confirmed", label, claim.mediaId());
                yield MediaConfirmation.CONFIRMED;
            }
            case CLAIM_LOST -> MediaConfirmation.TRY_AGAIN;
            case RESERVATION_LAPSED -> {
                log.warn("{} {} was confirmed after its upload reservation lapsed", label, claim.mediaId());
                yield discard(server, claim, uploadKey, MediaConfirmation.RESERVATION_LAPSED);
            }
        };
    }

    private MediaConfirmation completeRewritten(Server server, MediaUploadClaim claim, String uploadKey, MediaFileCheck.Rewritten<V> rewritten) {
        String replacementKey = StorageKeyUtils.siblingKey(uploadKey);
        if (!storageLimitPolicy.reserveReplacement(uploadKey, replacementKey, rewritten.size())) {
            return settle(server, claim, uploadKey, Recorded.RESERVATION_LAPSED);
        }
        try (InputStream file = rewritten.open()) {
            objectStorage.write(replacementKey, file, rewritten.size(), contentType);
        } catch (IOException | RuntimeException e) {
            removeReplacementAfter(e, server, replacementKey);
            return retryLater(claim, e);
        }
        UploadedFile replacement = new UploadedFile(replacementKey, rewritten.size());
        Recorded recorded;
        try {
            recorded = unitOfWork.write(() -> record(server, claim, replacement, rewritten.value()));
        } catch (RuntimeException e) {
            removeReplacementAfter(e, server, replacementKey);
            throw e;
        }
        if (recorded == Recorded.COMPLETED) {
            storageDeletionService.discard(server, uploadKey);
        } else {
            removeReplacement(server, replacementKey);
        }
        return settle(server, claim, uploadKey, recorded);
    }

    private void removeReplacement(Server server, String replacementKey) {
        storageDeletionService.discard(server, replacementKey);
    }

    private void removeReplacementAfter(Exception failure, Server server, String replacementKey) {
        try {
            removeReplacement(server, replacementKey);
        } catch (RuntimeException e) {
            failure.addSuppressed(e);
        }
    }

    private void logRefusal(MediaUploadClaim claim, MediaFileCheck.Refused<V> refused) {
        switch (refused.refusal()) {
            case FILE_INVALID -> log.warn("{} {} was rejected: {}", label, claim.mediaId(), refused.problem());
            case TARGET_EXEMPT -> log.debug("{} {} was refused: {}", label, claim.mediaId(), refused.problem());
        }
    }

    private MediaFileCheck<V> validate(U upload, StoredObject object) throws IOException {
        try (InputStream file = objectStorage.read(object.key())) {
            return validator.check(upload, file, object.size());
        }
    }

    private MediaConfirmation retryLater(MediaUploadClaim claim, Exception failure) {
        unitOfWork.write(() -> uploads.release(claim));
        log.warn("{} {} could not be validated and stays pending: {}", label, claim.mediaId(), failure.toString());
        return MediaConfirmation.TRY_AGAIN;
    }

    private MediaConfirmation discard(Server server, MediaUploadClaim claim, @Nullable String storageKey, MediaConfirmation outcome) {
        if (!unitOfWork.write(() -> uploads.fail(claim))) {
            return MediaConfirmation.TRY_AGAIN;
        }
        if (storageKey != null) {
            storageDeletionService.discard(server, storageKey);
        }
        return outcome;
    }

    private Recorded record(Server server, MediaUploadClaim claim, UploadedFile file, V validated) {
        if (!uploads.hold(claim)) {
            return Recorded.CLAIM_LOST;
        }
        UploadConfirmation confirmation = storageMetadataService.confirmUpload(server, file.storageKey(), file.size(), contentType);
        if (!confirmation.recorded()) {
            return Recorded.RESERVATION_LAPSED;
        }
        return uploads.complete(claim, file, validated) ? Recorded.COMPLETED : Recorded.CLAIM_LOST;
    }

    private static Optional<MediaConfirmation> settledOutcome(PendingUpload upload) {
        return switch (upload.status()) {
            case COMPLETE -> Optional.of(MediaConfirmation.CONFIRMED);
            case FAILED -> Optional.of(MediaConfirmation.ALREADY_FAILED);
            case PENDING -> Optional.empty();
        };
    }

    private enum Recorded { COMPLETED, CLAIM_LOST, RESERVATION_LAPSED }
}
