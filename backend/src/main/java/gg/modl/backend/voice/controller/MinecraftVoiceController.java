package gg.modl.backend.voice.controller;

import gg.modl.backend.infrastructure.authorization.MemberAccessible;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.NetworkVoiceRoster;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.voice.service.VoiceExemptionService;
import gg.modl.backend.voice.service.VoiceStaffCaptureService;
import gg.modl.proto.modl.v1.VoiceExemptionAnswer;
import gg.modl.proto.modl.v1.VoiceExemptionQuery;
import gg.modl.proto.modl.v1.VoiceStaffCaptureRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MinecraftVoiceController {
    static final String EXEMPTIONS_PATH = RESTMappingV3.PREFIX_MINECRAFT + "/voice/exemptions";
    static final String STAFF_CAPTURE_PATH = RESTMappingV3.PREFIX_MINECRAFT + "/players/{uuid}/voice-capture";

    private final VoiceExemptionService exemptions;
    private final VoiceStaffCaptureService staffCaptures;
    private final NetworkVoiceRoster placements;

    @PostMapping(value = EXEMPTIONS_PATH, consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    @MemberAccessible
    public VoiceExemptionAnswer exemptions(@RequestBody @Valid VoiceExemptionQuery query, HttpServletRequest request) {
        MinecraftCredential credential = RequestUtil.getMinecraftCredential(request);
        String keyName = credential.keyName();
        Predicate<String> answerable = credential.isMemberOnly()
            ? uuid -> keyName != null && placements.placedOn(uuid, keyName)
            : uuid -> true;
        VoiceExemptionService.Answer answer = exemptions.answer(query.getPlayerUuidsList(), answerable);
        return VoiceExemptionAnswer.newBuilder()
            .addAllExemptUuids(answer.exempt())
            .addAllUnplacedUuids(answer.unanswered())
            .build();
    }

    @PostMapping(value = STAFF_CAPTURE_PATH, consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public ResponseEntity<Void> staffCapture(@PathVariable String uuid, @RequestBody @Valid VoiceStaffCaptureRequest body, HttpServletRequest request) {
        MinecraftIssuer issuer = MinecraftIssuer.of(body.hasIssuerId() ? body.getIssuerId() : null, body.getConsole());
        staffCaptures.authorize(RequestUtil.getRequestServer(request), issuer, uuid, body.getReason(),
            body.hasTicketId() ? body.getTicketId() : null);
        return ResponseEntity.noContent().build();
    }
}
