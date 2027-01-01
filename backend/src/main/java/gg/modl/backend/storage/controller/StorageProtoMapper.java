package gg.modl.backend.storage.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.storage.UploadFormat;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import gg.modl.proto.modl.v1.MediaConfigResponse;
import gg.modl.proto.modl.v1.MediaSupportedTypes;
import java.util.List;
import java.util.Map;

final class StorageProtoMapper {

    private StorageProtoMapper() {
    }

    static MediaConfigResponse toMediaConfigResponse(Map<String, List<UploadFormat>> supportedFormats,
                                                     Map<String, Long> fileSizeLimits,
                                                     String publicBaseUrl) {
        MediaConfigResponse.Builder builder = MediaConfigResponse.newBuilder()
            .setPublicBaseUrl(stringValue(publicBaseUrl))
            .putAllFileSizeLimits(fileSizeLimits);
        supportedFormats.forEach((key, formats) -> builder.putSupportedTypes(key, toSupportedTypes(formats)));
        return builder.build();
    }

    private static MediaSupportedTypes toSupportedTypes(List<UploadFormat> formats) {
        MediaSupportedTypes.Builder supported = MediaSupportedTypes.newBuilder()
            .addAllTypes(formats.stream().map(UploadFormat::contentType).sorted().toList());
        formats.forEach(format -> format.endings().forEach(ending -> supported.putEndings(ending, format.contentType())));
        return supported.build();
    }

    static gg.modl.proto.modl.v1.PresignUploadResponse toPresignUploadResponse(PresignUploadResponse model) {
        gg.modl.proto.modl.v1.PresignUploadResponse.Builder builder = gg.modl.proto.modl.v1.PresignUploadResponse.newBuilder()
            .setPresignedUrl(stringValue(model.presignedUrl()))
            .setKey(stringValue(model.key()))
            .setMethod(stringValue(model.method()));
        if (model.expiresAt() != null) {
            builder.setExpiresAt(toTimestamp(model.expiresAt()));
        }
        if (model.requiredHeaders() != null) {
            builder.putAllRequiredHeaders(model.requiredHeaders());
        }
        return builder.build();
    }

    static gg.modl.proto.modl.v1.UploadResponse toUploadResponse(UploadResponse model) {
        return gg.modl.proto.modl.v1.UploadResponse.newBuilder()
            .setKey(stringValue(model.key()))
            .setUrl(stringValue(model.url()))
            .setFileName(stringValue(model.fileName()))
            .setSize(model.size())
            .setContentType(stringValue(model.contentType()))
            .build();
    }
}
