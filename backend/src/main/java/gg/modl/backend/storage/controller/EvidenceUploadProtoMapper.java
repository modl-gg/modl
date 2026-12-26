package gg.modl.backend.storage.controller;

import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import gg.modl.backend.storage.service.EvidenceUploadService;
import gg.modl.proto.modl.v1.EvidenceUploadConfirmed;
import gg.modl.proto.modl.v1.EvidenceUploadGrant;
import gg.modl.proto.modl.v1.EvidenceUploadSubmitted;
import gg.modl.proto.modl.v1.EvidenceUploadTokenInfo;

final class EvidenceUploadProtoMapper {
    private static final int OK = 200;
    private static final String SUBMITTED_MESSAGE = "Evidence uploaded successfully";

    private EvidenceUploadProtoMapper() {
    }

    static EvidenceUploadTokenInfo toProto(EvidenceUploadService.TokenInfo info) {
        return EvidenceUploadTokenInfo.newBuilder()
            .setStatus(OK)
            .setPunishmentId(info.punishmentId())
            .setPlayerName(info.playerName())
            .setIssuerName(info.issuerName())
            .setMaxUploadBytes(info.maxUploadBytes())
            .setMaxFiles(RequestValidationLimits.EVIDENCE_MAX_ITEMS)
            .build();
    }

    static EvidenceUploadGrant toProto(PresignUploadResponse upload) {
        return EvidenceUploadGrant.newBuilder()
            .setStatus(OK)
            .setPresignedUrl(upload.presignedUrl())
            .setKey(upload.key())
            .setExpiresAt(upload.expiresAt().toString())
            .setMethod(upload.method())
            .putAllRequiredHeaders(upload.requiredHeaders())
            .build();
    }

    static EvidenceUploadConfirmed toProto(UploadResponse upload) {
        return EvidenceUploadConfirmed.newBuilder()
            .setStatus(OK)
            .setKey(upload.key())
            .setUrl(upload.url())
            .setFileName(upload.fileName())
            .setSize(upload.size())
            .setContentType(upload.contentType())
            .build();
    }

    static EvidenceUploadSubmitted submitted() {
        return EvidenceUploadSubmitted.newBuilder().setStatus(OK).setMessage(SUBMITTED_MESSAGE).build();
    }
}
