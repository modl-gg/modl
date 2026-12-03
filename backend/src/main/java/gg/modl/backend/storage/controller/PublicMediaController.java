package gg.modl.backend.storage.controller;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.service.MediaAccessService;
import gg.modl.backend.storage.service.MediaValidationService;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.UploadOrchestrationService;
import gg.modl.proto.modl.v1.ConfirmUploadRequest;
import gg.modl.proto.modl.v1.MediaConfigResponse;
import gg.modl.proto.modl.v1.PresignUploadRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PUBLIC_MEDIA)
@RequiredArgsConstructor
public class PublicMediaController {
    private final ObjectStorage objectStorage;
    private final MediaValidationService validationService;
    private final MediaAccessService mediaAccessService;
    private final UploadOrchestrationService uploadOrchestrationService;
    private final ClientIpResolver clientIpResolver;

    private static final List<String> PUBLIC_ALLOWED_UPLOAD_TYPES = List.of("appeal", "ticket", "tickets");
    static final String TYPE_NOT_ALLOWED_CODE = "UPLOAD_TYPE_NOT_ALLOWED";
    static final String TYPE_NOT_ALLOWED_MESSAGE = "Upload type not allowed for public uploads. Allowed: appeal, ticket, and tickets";

    @GetMapping("/config")
    public ResponseEntity<MediaConfigResponse> getMediaConfig() {
        return ResponseEntity.ok(StorageProtoMapper.toMediaConfigResponse(
            validationService.getAllSupportedTypes(),
            validationService.getAllSizeLimits(),
            objectStorage.publicBaseUrl()
        ));
    }

    @PostMapping("/presign")
    public ResponseEntity<?> getPresignedUploadUrl(
        @RequestBody PresignUploadRequest presignRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String uploadType = presignRequest.getUploadType();
        String entityId = presignRequest.hasEntityId() ? presignRequest.getEntityId() : null;
        String normalizedEntityId = entityId != null ? entityId.trim() : null;
        String accessToken = presignRequest.hasAccessToken() ? presignRequest.getAccessToken() : null;

        if (!PUBLIC_ALLOWED_UPLOAD_TYPES.contains(uploadType)) {
            throw new ValidationException(TYPE_NOT_ALLOWED_MESSAGE, TYPE_NOT_ALLOWED_CODE);
        }

        mediaAccessService.requirePublicUploadAccess(server, uploadType, normalizedEntityId, accessToken);

        PresignUploadResponse upload = uploadOrchestrationService.presign(server,
            new UploadOrchestrationService.UploadPresignRequest(
                StorageKeyUtils.normalizeUploadType(uploadType),
                presignRequest.getFileName(),
                presignRequest.getContentType(),
                presignRequest.getFileSize(),
                normalizedEntityId,
                clientIpResolver.resolveNetwork(request)
            ));
        return ResponseEntity.ok(StorageProtoMapper.toPresignUploadResponse(upload));
    }

    @PostMapping("/confirm")
    public ResponseEntity<?> confirmUpload(
        @RequestBody ConfirmUploadRequest confirmRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String key = confirmRequest.getKey();
        validationService.assertKeyOwnedByServer(server, key);

        String uploadType = validationService.extractUploadType(key);
        String entityId = validationService.extractEntityId(key);
        if (!PUBLIC_ALLOWED_UPLOAD_TYPES.contains(uploadType)) {
            throw new ForbiddenException("Upload type not allowed for public confirmation", TYPE_NOT_ALLOWED_CODE);
        }
        if (entityId == null || entityId.isBlank()) {
            throw new ValidationException("Invalid upload key");
        }

        mediaAccessService.requirePublicUploadAccess(server, uploadType, entityId,
            confirmRequest.hasAccessToken() ? confirmRequest.getAccessToken() : null);

        return ResponseEntity.ok(StorageProtoMapper.toUploadResponse(uploadOrchestrationService.confirm(server, key)));
    }
}
