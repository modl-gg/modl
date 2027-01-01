package gg.modl.backend.storage.controller;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import gg.modl.backend.storage.service.MediaValidationService;
import gg.modl.backend.storage.service.PanelMediaUploadService;
import gg.modl.backend.storage.service.UploadOrchestrationService;
import gg.modl.backend.storage.service.Uploader;
import gg.modl.proto.modl.v1.ConfirmUploadRequest;
import gg.modl.proto.modl.v1.MediaConfigResponse;
import gg.modl.proto.modl.v1.PresignUploadRequest;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_MEDIA)
@RequiresPanelPermission(view = PermissionService.ADMIN_SETTINGS_VIEW_CONTENT, modify = PermissionService.ADMIN_SETTINGS_MODIFY_CONTENT)
@RequiredArgsConstructor
public class PanelMediaController {
    private final ObjectStorage objectStorage;
    private final MediaValidationService validationService;
    private final PanelMediaUploadService panelMediaUploadService;

    @GetMapping("/config")
    @RequiresPanelPermission(rule = PanelAccessRule.PERMIT_ALL)
    public ResponseEntity<MediaConfigResponse> getMediaConfig() {
        return ResponseEntity.ok(StorageProtoMapper.toMediaConfigResponse(
            validationService.supportedFormats(),
            validationService.sizeLimits(),
            objectStorage.publicBaseUrl()
        ));
    }

    @PostMapping("/presign")
    @RequiresPanelPermission(rule = PanelAccessRule.PERMIT_ALL)
    public ResponseEntity<?> getPresignedUploadUrl(
        @RequestBody PresignUploadRequest presignRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String staffEmail = RequestUtil.requireSessionEmail(request);
        PresignUploadResponse upload = panelMediaUploadService.presign(server,
            staffEmail,
            new UploadOrchestrationService.UploadPresignRequest(
                presignRequest.getUploadType(),
                presignRequest.getFileName(),
                presignRequest.getContentType(),
                presignRequest.getFileSize(),
                presignRequest.hasEntityId() ? presignRequest.getEntityId() : null,
                new Uploader.Staff(staffEmail)
            ));
        return ResponseEntity.ok(StorageProtoMapper.toPresignUploadResponse(upload));
    }

    @PostMapping("/confirm")
    @RequiresPanelPermission(rule = PanelAccessRule.PERMIT_ALL)
    public ResponseEntity<?> confirmUpload(
        @RequestBody ConfirmUploadRequest confirmRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        UploadResponse upload = panelMediaUploadService.confirm(server, RequestUtil.requireSessionEmail(request),
            confirmRequest.getKey());
        return ResponseEntity.ok(StorageProtoMapper.toUploadResponse(upload));
    }
}
