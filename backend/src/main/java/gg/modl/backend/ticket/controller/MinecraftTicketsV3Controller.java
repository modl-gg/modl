package gg.modl.backend.ticket.controller;

import gg.modl.backend.infrastructure.authorization.MemberAccessible;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.service.MemberRequestPolicy;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.dto.response.MinecraftPlayerTicketView;
import gg.modl.backend.ticket.dto.response.MinecraftTicketListItemView;
import gg.modl.backend.ticket.dto.response.MinecraftTicketLookupView;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import gg.modl.proto.modl.v1.ClaimTicketResponse;
import gg.modl.proto.modl.v1.MinecraftClaimTicketRequest;
import gg.modl.proto.modl.v1.MinecraftCreateTicketRequest;
import gg.modl.proto.modl.v1.MinecraftCreateTicketResponse;
import gg.modl.proto.modl.v1.MinecraftTicketDetailResponse;
import gg.modl.proto.modl.v1.MinecraftTicketsByIdsRequest;
import gg.modl.proto.modl.v1.TicketsResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV3.PREFIX_MINECRAFT + "/tickets")
@RequiredArgsConstructor
@Validated
public class MinecraftTicketsV3Controller {
    private final MinecraftTicketService minecraftTicketService;
    private final MemberRequestPolicy memberRequestPolicy;

    @PostMapping(
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    @MemberAccessible
    public ResponseEntity<MinecraftCreateTicketResponse> createTicket(
        @RequestBody @Valid MinecraftCreateTicketRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        Ticket ticket = minecraftTicketService.createMinecraftTicket(
            server,
            memberRequestPolicy.admitTicket(httpRequest, MinecraftTicketProtoMapper.toCreateTicketRequest(request)),
            request.getVoiceClipIdsList(),
            memberRequestPolicy.member(httpRequest)
        );

        return ResponseEntity.ok(MinecraftTicketProtoMapper.toCreateTicketResponse(
            200,
            true,
            ticket.getId(),
            "Ticket created successfully",
            minecraftTicketService.publicUrl(ticket)
        ));
    }

    @PostMapping(
        value = "/unfinished",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<MinecraftCreateTicketResponse> createUnfinishedTicket(
        @RequestBody @Valid MinecraftCreateTicketRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        Ticket ticket = minecraftTicketService.createUnfinishedMinecraftTicket(
            server,
            MinecraftTicketProtoMapper.toCreateTicketRequest(request)
        );

        return ResponseEntity.ok(MinecraftTicketProtoMapper.toCreateTicketResponse(
            200,
            true,
            ticket.getId(),
            "Ticket draft created - complete the form on the panel",
            minecraftTicketService.publicUrl(ticket)
        ));
    }

    @GetMapping(produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public ResponseEntity<TicketsResponse> getAllTickets(
        @RequestParam(required = false) @Nullable String status,
        @RequestParam(required = false) @Nullable String type,
        @RequestParam(defaultValue = "50")
        @Min(RequestValidationLimits.PAGINATION_LIMIT_MIN)
        @Max(RequestValidationLimits.PAGINATION_LIMIT_MAX)
        int limit,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        List<MinecraftTicketListItemView> tickets = minecraftTicketService.getMinecraftTickets(server, status, type, limit)
            .stream()
            .map(minecraftTicketService::toTicketListItem)
            .toList();

        return ResponseEntity.ok(MinecraftTicketProtoMapper.toTicketsResponse(200, tickets));
    }

    @GetMapping(
        value = "/player/{uuid}",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<TicketsResponse> getPlayerTickets(
        @PathVariable String uuid,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        List<MinecraftPlayerTicketView> tickets = minecraftTicketService.getMinecraftTicketsByCreator(server, uuid, 50)
            .stream()
            .map(minecraftTicketService::toPlayerTicketItem)
            .toList();

        return ResponseEntity.ok(MinecraftTicketProtoMapper.toPlayerTicketsResponse(200, tickets));
    }

    @GetMapping(
        value = "/{id}",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<MinecraftTicketDetailResponse> getTicket(
        @PathVariable String id,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        Ticket ticket = minecraftTicketService.getMinecraftTicket(server, id)
            .orElseThrow(MinecraftTicketRefusals::ticketNotFound);

        return ResponseEntity.ok(MinecraftTicketProtoMapper.toTicketDetailResponse(
            200,
            minecraftTicketService.toTicketDetail(ticket)
        ));
    }

    @PostMapping(
        value = "/{id}/claim",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<ClaimTicketResponse> claimTicket(
        @PathVariable String id,
        @RequestBody @Valid MinecraftClaimTicketRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        MinecraftTicketService.MinecraftTicketClaimResult result = minecraftTicketService.claimMinecraftTicket(
            server,
            id,
            MinecraftTicketProtoMapper.toClaimTicketRequest(request)
        );

        return switch (result.status()) {
            case NOT_FOUND -> throw MinecraftTicketRefusals.ticketNotFound();
            case ALREADY_LINKED -> throw MinecraftTicketRefusals.alreadyLinked();
            case SUCCESS -> ResponseEntity.ok(MinecraftTicketProtoMapper.toClaimTicketSuccess(
                "Ticket successfully linked to your account",
                id,
                result.subject(),
                minecraftTicketService.publicUrl(result.ticket())
            ));
        };
    }

    @PostMapping(
        value = "/by-ids",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<TicketsResponse> getTicketsByIds(
        @RequestBody(required = false) @Valid @Nullable MinecraftTicketsByIdsRequest request,
        HttpServletRequest httpRequest
    ) {
        if (request == null || request.getIdsCount() == 0) {
            return ResponseEntity.ok(MinecraftTicketProtoMapper.toLookupTicketsResponse(200, List.of()));
        }

        Server server = RequestUtil.getRequestServer(httpRequest);
        List<MinecraftTicketLookupView> tickets = minecraftTicketService.getMinecraftTicketsByIds(server, request.getIdsList())
            .stream()
            .map(minecraftTicketService::toTicketLookupItem)
            .toList();

        return ResponseEntity.ok(MinecraftTicketProtoMapper.toLookupTicketsResponse(200, tickets));
    }
}
