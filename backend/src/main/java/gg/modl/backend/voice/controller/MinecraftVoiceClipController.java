package gg.modl.backend.voice.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.infrastructure.authorization.MemberAccessible;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.service.VoiceClipConfirmationService;
import gg.modl.backend.voice.service.VoiceClipService;
import gg.modl.backend.voice.service.VoiceClipUpload;
import gg.modl.backend.voice.service.VoiceClipUploadTarget;
import gg.modl.proto.modl.v1.MediaStatus;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceClipConfirmResponse;
import gg.modl.proto.modl.v1.VoiceClipUploadRequest;
import gg.modl.proto.modl.v1.VoiceClipUploadResponse;
import gg.modl.proto.modl.v1.VoicePluginKind;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV3.MINECRAFT_VOICE_CLIPS)
@RequiredArgsConstructor
public class MinecraftVoiceClipController {
    static final Duration VALIDATION_RETRY_AFTER = Duration.ofSeconds(5);

    private final VoiceClipService clips;
    private final VoiceClipConfirmationService confirmations;

    @PostMapping(value = "/upload", consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    @MemberAccessible
    public VoiceClipUploadResponse upload(@RequestBody VoiceClipUploadRequest request, HttpServletRequest httpRequest) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        MinecraftCredential credential = RequestUtil.getMinecraftCredential(httpRequest);
        VoiceClipUploadTarget created = clips.initUpload(server, credential, new VoiceClipUpload(
            request.getTargetUuid(),
            request.getSizeBytes(),
            request.getDurationMs(),
            request.getTrackCount(),
            request.getMcVersion(),
            request.getServerName(),
            request.hasCaptureRequestId() ? request.getCaptureRequestId() : null,
            reasonOf(request.getReason()),
            pluginOf(request.getVoicePlugin().getKind()),
            request.getVoicePlugin().getVersion()));
        UploadTarget target = created.target();
        return VoiceClipUploadResponse.newBuilder()
            .setClipId(created.clipId())
            .setUploadUrl(target.url())
            .putAllHeaders(target.headers())
            .setExpiresAt(toTimestamp(target.expiresAt()))
            .build();
    }

    @PostMapping(value = "/{clipId}/confirm", produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    @MemberAccessible
    public VoiceClipConfirmResponse confirm(@PathVariable String clipId, HttpServletRequest httpRequest) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        MinecraftCredential credential = RequestUtil.getMinecraftCredential(httpRequest);
        return switch (confirmations.confirm(server, clipId, Optional.ofNullable(credential.keyId()))) {
            case CONFIRMED -> VoiceClipConfirmResponse.newBuilder()
                .setClipId(clipId)
                .setStatus(MediaStatus.MEDIA_STATUS_COMPLETE)
                .build();
            case NOT_FOUND -> throw VoiceFailures.clipNotFound();
            case UPLOAD_MISSING -> throw VoiceFailures.uploadMissing();
            case FILE_INVALID -> throw VoiceFailures.fileInvalid();
            case TARGET_EXEMPT -> throw VoiceFailures.targetExempt();
            case RESERVATION_LAPSED -> throw VoiceFailures.uploadExpired();
            case ALREADY_FAILED -> throw VoiceFailures.uploadFailed();
            case TRY_AGAIN -> throw VoiceFailures.validationUnavailable(VALIDATION_RETRY_AFTER);
        };
    }

    static VoiceClipReason reasonOf(VoiceCaptureReason reason) {
        return switch (reason) {
            case VOICE_CAPTURE_REASON_STAFF -> VoiceClipReason.STAFF;
            case VOICE_CAPTURE_REASON_LIVE_FLAG -> VoiceClipReason.LIVE_FLAG;
            case VOICE_CAPTURE_REASON_REPORT -> VoiceClipReason.REPORT;
            case VOICE_CAPTURE_REASON_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("The capture reason is not known");
        };
    }

    static VoicePluginName pluginOf(VoicePluginKind kind) {
        return switch (kind) {
            case VOICE_PLUGIN_KIND_PLASMO_VOICE -> VoicePluginName.PLASMO_VOICE;
            case VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT -> VoicePluginName.SIMPLE_VOICE_CHAT;
            case VOICE_PLUGIN_KIND_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("The voice plugin is not known");
        };
    }
}
