package gg.modl.backend.appeal.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.valuesToObjects;

import gg.modl.backend.appeal.data.TypedAppealCode;
import gg.modl.backend.appeal.service.AppealCodeService;
import gg.modl.backend.appeal.service.AppealService;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestHeader;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.infrastructure.web.ClientNetworkResolver;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.access.PublicRecordAccessService;
import gg.modl.backend.ticket.access.PublicRecordVerificationService;
import gg.modl.backend.ticket.access.PublicVerificationProtoMapper;
import gg.modl.backend.ticket.access.VerificationCodeSent;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.dto.response.OpenedTicket;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.proto.modl.v1.AddAppealReplyRequest;
import gg.modl.proto.modl.v1.AddPublicAppealReplyResponse;
import gg.modl.proto.modl.v1.CreateAppealRequest;
import gg.modl.proto.modl.v1.CreatePublicAppealResponse;
import gg.modl.proto.modl.v1.PanelResource;
import gg.modl.proto.modl.v1.PublicAppealResponse;
import gg.modl.proto.modl.v1.PublicTicketVerificationRequestResponse;
import gg.modl.proto.modl.v1.PublicTicketVerificationResponse;
import gg.modl.proto.modl.v1.RequestAppealCodeRequest;
import gg.modl.proto.modl.v1.RequestAppealCodeResponse;
import gg.modl.proto.modl.v1.VerifyTicketCodeRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PUBLIC_APPEALS)
@RequiredArgsConstructor
public class PublicAppealController {
    private final AppealService appealService;
    private final AppealCodeService appealCodeService;
    private final PublicRecordAccessService recordAccessService;
    private final PublicRecordVerificationService recordVerificationService;
    private final RealtimeEventPublisher realtimeEventPublisher;
    private final ClientIpResolver clientIpResolver;
    private final ClientNetworkResolver clientNetworkResolver;

    @GetMapping("/{id}")
    public ResponseEntity<PublicAppealResponse> getAppeal(
        @PathVariable String id,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        Ticket appeal = requireAccess(server, id, request);

        TicketResponse appealResponse = appealService.toResponse(server, appeal);
        return ResponseEntity.ok(PublicAppealProtoMapper.toPublicAppealResponse(appealResponse));
    }

    @PostMapping
    public ResponseEntity<CreatePublicAppealResponse> createAppeal(
        @RequestBody CreateAppealRequest createRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);

        OpenedTicket appeal = appealService.createAppeal(server,
            PublicAppealProtoMapper.fromCreateAppealRequest(createRequest),
            new TypedAppealCode(createRequest.hasCode() ? createRequest.getCode() : null, clientNetworkResolver.publicNetwork(request)));
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_APPEALS, appeal.id());
        return ResponseEntity.status(HttpStatus.CREATED).body(PublicAppealProtoMapper.toCreateAppealResponse(appeal));
    }

    @PostMapping("/codes")
    public RequestAppealCodeResponse requestCode(@RequestBody RequestAppealCodeRequest codeRequest, HttpServletRequest request) {
        return PublicAppealProtoMapper.toCodeResponse(
            appealCodeService.offer(RequestUtil.getRequestServer(request), codeRequest.getPunishmentId()));
    }

    @PostMapping("/{id}/replies")
    public ResponseEntity<AddPublicAppealReplyResponse> addReply(
        @PathVariable String id,
        @RequestBody AddAppealReplyRequest replyRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String appealId = requireAccess(server, id, request).getId();

        List<Object> attachments = valuesToObjects(replyRequest.getAttachmentsList());
        TicketReply reply = appealService.addPublicReply(server, appealId, replyRequest.getContent(), attachments);
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_APPEALS, appealId);
        return ResponseEntity.status(HttpStatus.CREATED).body(PublicAppealProtoMapper.toAddReplyResponse(reply));
    }

    @PostMapping("/{id}/request-verification")
    public ResponseEntity<PublicTicketVerificationRequestResponse> requestVerification(
        @PathVariable String id,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        Ticket appeal = requireVerifiableAppeal(server, id);

        VerificationCodeSent sent = recordVerificationService.sendVerificationCode(
            server, appeal, request.getHeader(RequestHeader.RECORD_TOKEN), clientNetworkResolver.publicNetwork(request));
        return ResponseEntity.ok(PublicVerificationProtoMapper.toRequestVerificationResponse(sent));
    }

    @PostMapping("/{id}/verify")
    public ResponseEntity<PublicTicketVerificationResponse> verifyCode(
        @PathVariable String id,
        @RequestBody VerifyTicketCodeRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String token = recordVerificationService.verifyCode(
            server, requireVerifiableAppeal(server, id), body.getCode(), clientIpResolver.resolveNetwork(request));
        return ResponseEntity.ok(PublicVerificationProtoMapper.toVerifyResponse(token));
    }

    private Ticket requireVerifiableAppeal(Server server, String id) {
        return recordVerificationService.requireVerifiableRecord(appealService.getAppealRaw(server, id).orElse(null));
    }

    private Ticket requireAccess(Server server, String id, HttpServletRequest request) {
        return recordAccessService.requireAccess(server, appealService.getAppealRaw(server, id).orElse(null),
            request.getHeader(RequestHeader.RECORD_TOKEN)).record();
    }
}
