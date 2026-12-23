package gg.modl.backend.storage.controller;

import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.storage.dto.request.EvidenceConfirmUploadRequest;
import gg.modl.backend.storage.dto.request.EvidencePresignUploadRequest;
import gg.modl.backend.storage.dto.request.SubmitEvidenceRequest;
import gg.modl.backend.storage.service.EvidenceUploadService;
import gg.modl.proto.modl.v1.EvidenceUploadConfirmed;
import gg.modl.proto.modl.v1.EvidenceUploadGrant;
import gg.modl.proto.modl.v1.EvidenceUploadSubmitted;
import gg.modl.proto.modl.v1.EvidenceUploadTokenInfo;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
    public EvidenceUploadTokenInfo validateToken(@PathVariable String token) {
        return EvidenceUploadProtoMapper.toProto(evidenceUploadService.validateToken(token));
    }

    @PostMapping("/{token}/presign")
    public EvidenceUploadGrant presignUpload(
        @PathVariable String token,
        @RequestBody @Valid EvidencePresignUploadRequest body
    ) {
        return EvidenceUploadProtoMapper.toProto(evidenceUploadService.presignUpload(token, body));
    }

    @PostMapping("/{token}/confirm")
    public EvidenceUploadConfirmed confirmUpload(
        @PathVariable String token,
        @RequestBody @Valid EvidenceConfirmUploadRequest body
    ) {
        return EvidenceUploadProtoMapper.toProto(evidenceUploadService.confirmUpload(token, body));
    }

    @PostMapping("/{token}/submit")
    public EvidenceUploadSubmitted submitEvidence(
        @PathVariable String token,
        @RequestBody @Valid SubmitEvidenceRequest request
    ) {
        evidenceUploadService.submitEvidence(token, request);
        return EvidenceUploadProtoMapper.submitted();
    }
}
