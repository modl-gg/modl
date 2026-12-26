package gg.modl.backend.livemoderation.controller;

import gg.modl.backend.infrastructure.authorization.MemberAccessible;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.livemoderation.voice.MicrophoneActivity;
import gg.modl.backend.livemoderation.voice.VoiceSegmentIntake;
import gg.modl.proto.modl.v1.VoiceActivityBatchRequest;
import gg.modl.proto.modl.v1.VoiceSegmentAccepted;
import gg.modl.proto.modl.v1.VoiceSegmentUpload;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MinecraftVoiceSegmentController {
    private final VoiceSegmentIntake segments;
    private final MicrophoneActivity microphones;

    @PostMapping(value = RESTMappingV3.MINECRAFT_VOICE_SEGMENTS, consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    @MemberAccessible
    public VoiceSegmentAccepted segment(@RequestBody @Valid VoiceSegmentUpload upload, HttpServletRequest request) {
        return VoiceSegmentAccepted.newBuilder()
            .setSegmentId(segments.accept(RequestUtil.requireMinecraftCredential(request), upload))
            .build();
    }

    @PostMapping(value = RESTMappingV3.MINECRAFT_VOICE_ACTIVITY, consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    @MemberAccessible
    public ResponseEntity<Void> activity(@RequestBody @Valid VoiceActivityBatchRequest body, HttpServletRequest request) {
        microphones.record(RequestUtil.requireMinecraftCredential(request), body.getEntriesList());
        return ResponseEntity.noContent().build();
    }
}
