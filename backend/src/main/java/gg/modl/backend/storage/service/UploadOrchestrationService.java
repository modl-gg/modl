package gg.modl.backend.storage.service;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.PublicUpload;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UploadOrchestrationService {
    public static final String UPLOAD_INVALID_CODE = "UPLOAD_INVALID";
    public static final String UPLOAD_NOT_FOUND_CODE = "UPLOAD_NOT_FOUND";
    private static final String UPLOAD_NOT_FOUND_MESSAGE = "The file was not uploaded or the upload link expired";

    private final MediaValidationService validationService;
    private final ObjectStorage objectStorage;
    private final StorageMetadataService storageMetadataService;
    private final StorageLimitPolicy storageLimitPolicy;

    public PresignUploadResponse presign(UploadPresignRequest request) {
        Optional<String> rejection = validationService.rejectionOf(
            request.fileName(),
            request.contentType(),
            request.fileSize(),
            request.uploadType(),
            request.publicClientNetwork() != null
        );
        if (rejection.isPresent()) {
            throw new ValidationException(rejection.get(), UPLOAD_INVALID_CODE);
        }

        String key = StorageKeyUtils.buildKey(request.uploadType(), request.fileName(), request.entityId());
        Instant uploadDeadline = storageLimitPolicy.uploadDeadline();
        String publicClientNetwork = request.publicClientNetwork();
        if (publicClientNetwork != null) {
            storageLimitPolicy.reservePublic(key, request.fileSize(), uploadDeadline,
                publicUpload(request.entityId(), publicClientNetwork, key));
        } else {
            storageLimitPolicy.reserve(key, request.fileSize(), uploadDeadline);
        }
        UploadTarget target = presignReserved(key, request.contentType(), request.fileSize());
        return new PresignUploadResponse(target.url(), key, target.expiresAt(), target.method(), target.headers());
    }

    private UploadTarget presignReserved(String key, String contentType, long fileSize) {
        try {
            return objectStorage.presignUpload(key, contentType, fileSize);
        } catch (RuntimeException e) {
            storageLimitPolicy.cancel(key);
            throw e;
        }
    }

    public UploadResponse confirm(Server server, String key) {
        validationService.assertKeyInNamespace(key);

        StoredObject object = objectStorage.stat(key).orElseThrow(UploadOrchestrationService::uploadNotFound);
        UploadConfirmation confirmation = storageMetadataService.confirmUpload(server, key, object.size(), object.contentType());
        if (!confirmation.recorded()) {
            throw uploadNotFound();
        }
        return new UploadResponse(
            key,
            objectStorage.publicUrl(key),
            StorageKeyUtils.extractFileName(key),
            object.size(),
            object.contentType()
        );
    }

    private static ResourceNotFoundException uploadNotFound() {
        return new ResourceNotFoundException(UPLOAD_NOT_FOUND_MESSAGE, UPLOAD_NOT_FOUND_CODE);
    }

    public record UploadPresignRequest(
        String uploadType,
        String fileName,
        String contentType,
        long fileSize,
        @Nullable String entityId,
        @Nullable String publicClientNetwork
    ) {}

    private static PublicUpload publicUpload(@Nullable String entityId, String publicClientNetwork, String key) {
        return TempUploadKeys.isAnonymousTempEntity(entityId)
            ? PublicUpload.unattached(publicClientNetwork)
            : PublicUpload.forRecord(publicClientNetwork, StorageKeyUtils.parentPrefix(key));
    }
}
