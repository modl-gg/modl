package gg.modl.backend.storage.controller;

import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.storage.dto.request.EvidenceConfirmUploadRequest;
import gg.modl.backend.storage.dto.request.EvidencePresignUploadRequest;
import gg.modl.backend.storage.dto.request.SubmitEvidenceRequest;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import gg.modl.backend.storage.service.EvidenceUploadService;
import jakarta.validation.Valid;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PUBLIC_EVIDENCE_UPLOAD)
@RequiredArgsConstructor
public class EvidenceUploadController {

    private final EvidenceUploadService evidenceUploadService;

    @GetMapping("/{token}")
    public ResponseEntity<Map<String, Object>> validateToken(@PathVariable String token) {
        EvidenceUploadService.TokenInfo info = evidenceUploadService.validateToken(token);
        return ResponseEntity.ok(Map.of(
            "status", 200,
            "punishmentId", info.punishmentId(),
            "playerName", info.playerName(),
            "issuerName", info.issuerName(),
            "maxUploadBytes", info.maxUploadBytes()
        ));
    }

    @PostMapping("/{token}/presign")
    public ResponseEntity<Map<String, Object>> presignUpload(
        @PathVariable String token,
        @RequestBody @Valid EvidencePresignUploadRequest body
    ) {
        return presigned(evidenceUploadService.presignUpload(token, body));
    }

    @PostMapping("/{token}/confirm")
    public ResponseEntity<Map<String, Object>> confirmUpload(
        @PathVariable String token,
        @RequestBody @Valid EvidenceConfirmUploadRequest body
    ) {
        return confirmed(evidenceUploadService.confirmUpload(token, body));
    }

    private static ResponseEntity<Map<String, Object>> presigned(PresignUploadResponse upload) {
        return ResponseEntity.ok(Map.of(
            "status", 200,
            "presignedUrl", upload.presignedUrl(),
            "key", upload.key(),
            "expiresAt", upload.expiresAt().toString(),
            "method", upload.method(),
            "requiredHeaders", upload.requiredHeaders()
        ));
    }

    private static ResponseEntity<Map<String, Object>> confirmed(UploadResponse upload) {
        return ResponseEntity.ok(Map.of(
            "status", 200,
            "key", upload.key(),
            "url", upload.url(),
            "fileName", upload.fileName(),
            "size", upload.size(),
            "contentType", upload.contentType()
        ));
    }

    @PostMapping("/{token}/submit")
    public ResponseEntity<Map<String, Object>> submitEvidence(
        @PathVariable String token,
        @RequestBody @Valid SubmitEvidenceRequest request
    ) {
        evidenceUploadService.submitEvidence(token, request);
        return ResponseEntity.ok(Map.of(
            "status", 200,
            "message", "Evidence uploaded successfully"
        ));
    }
}
