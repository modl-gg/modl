package gg.modl.backend.ticket.controller;

import gg.modl.backend.infrastructure.authorization.MemberAccessible;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.controller.MediaShareProtoMapper;
import gg.modl.backend.serverkey.service.MemberRequestPolicy;
import gg.modl.backend.ticket.service.TicketEvidenceService.MediaRef;
import gg.modl.backend.ticket.service.TicketEvidenceService;
import gg.modl.proto.modl.v1.AttachTicketEvidenceRequest;
import gg.modl.proto.modl.v1.AttachTicketEvidenceResponse;
import gg.modl.proto.modl.v1.TicketMediaRef;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV3.MINECRAFT_TICKETS + "/{ticketId}/evidence")
@RequiredArgsConstructor
public class MinecraftTicketEvidenceController {
    private final TicketEvidenceService evidence;
    private final MemberRequestPolicy memberRequestPolicy;

    @PostMapping(consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE, produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    @MemberAccessible
    public AttachTicketEvidenceResponse attach(@PathVariable String ticketId, @RequestBody AttachTicketEvidenceRequest request,
                                               HttpServletRequest httpRequest) {
        List<MediaRef> requested = request.getMediaList().stream().map(MinecraftTicketEvidenceController::refOf).toList();
        List<MediaRef> attached = evidence.attach(
            RequestUtil.getRequestServer(httpRequest), ticketId, requested, memberRequestPolicy.member(httpRequest));
        AttachTicketEvidenceResponse.Builder response = AttachTicketEvidenceResponse.newBuilder();
        attached.forEach(ref -> response.addAttached(TicketMediaRef.newBuilder()
            .setKind(MediaShareProtoMapper.toProto(ref.kind()))
            .setId(ref.id())));
        return response.build();
    }

    private static MediaRef refOf(TicketMediaRef ref) {
        MediaKind kind = switch (ref.getKind()) {
            case MEDIA_KIND_REPLAY -> MediaKind.REPLAY;
            case MEDIA_KIND_VOICE -> MediaKind.VOICE;
            case MEDIA_KIND_UNSPECIFIED, UNRECOGNIZED -> throw new ValidationException("Name the kind of evidence");
        };
        return new MediaRef(kind, ref.getId());
    }
}
