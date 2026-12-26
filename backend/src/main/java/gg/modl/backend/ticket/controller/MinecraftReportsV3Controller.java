package gg.modl.backend.ticket.controller;

import static gg.modl.backend.infrastructure.proto.ProtoValidationSupport.optionalString;

import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.dto.response.MinecraftReportView;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import gg.modl.proto.modl.v1.DismissReportRequest;
import gg.modl.proto.modl.v1.MinecraftReportOperationResponse;
import gg.modl.proto.modl.v1.ReportsResponse;
import gg.modl.proto.modl.v1.ResolveReportRequest;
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
@RequestMapping(RESTMappingV3.PREFIX_MINECRAFT + "/reports")
@RequiredArgsConstructor
@Validated
public class MinecraftReportsV3Controller {
    private final MinecraftTicketService minecraftTicketService;

    @GetMapping(produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public ResponseEntity<ReportsResponse> getAllReports(
        @RequestParam(defaultValue = "open") String status,
        @RequestParam(required = false) @Nullable String type,
        @RequestParam(defaultValue = "50")
        @Min(RequestValidationLimits.PAGINATION_LIMIT_MIN)
        @Max(RequestValidationLimits.PAGINATION_LIMIT_MAX)
        int limit,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        List<MinecraftReportView> reports = minecraftTicketService.getMinecraftReports(server, status, type, limit);
        return ResponseEntity.ok(MinecraftTicketProtoMapper.toReportsResponse(200, reports));
    }

    @GetMapping(value = "/player/{uuid}", produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public ResponseEntity<ReportsResponse> getPlayerReports(
        @PathVariable String uuid,
        @RequestParam(defaultValue = "all") String status,
        @RequestParam(required = false) @Nullable String type,
        @RequestParam(defaultValue = "50")
        @Min(RequestValidationLimits.PAGINATION_LIMIT_MIN)
        @Max(RequestValidationLimits.PAGINATION_LIMIT_MAX)
        int limit,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        List<MinecraftReportView> reports = minecraftTicketService.getMinecraftReportsForPlayer(server, uuid, status, type, limit);
        return ResponseEntity.ok(MinecraftTicketProtoMapper.toReportsResponse(200, reports));
    }

    @PostMapping(
        value = "/{id}/dismiss",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<MinecraftReportOperationResponse> dismissReport(
        @PathVariable String id,
        @RequestBody @Valid DismissReportRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        MinecraftTicketService.ReportOperationResult result = minecraftTicketService.dismissMinecraftReport(
            server,
            id,
            MinecraftIssuer.of(optionalString(request.hasIssuerId(), request.getIssuerId()), request.getConsole()),
            request.getDismissedBy(),
            optionalString(request.hasReason(), request.getReason())
        );
        return reportOperationResponse(result, "Report dismissed");
    }

    @PostMapping(
        value = "/{id}/resolve",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<MinecraftReportOperationResponse> resolveReport(
        @PathVariable String id,
        @RequestBody @Valid ResolveReportRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        MinecraftTicketService.ReportOperationResult result = minecraftTicketService.resolveMinecraftReport(
            server,
            id,
            MinecraftIssuer.of(optionalString(request.hasIssuerId(), request.getIssuerId()), request.getConsole()),
            request.getResolvedBy(),
            request.getResolution(),
            request.getPunishmentId()
        );
        return reportOperationResponse(result, "Report resolved");
    }

    private static ResponseEntity<MinecraftReportOperationResponse> reportOperationResponse(
        MinecraftTicketService.ReportOperationResult result,
        String successMessage
    ) {
        if (result.status() == MinecraftTicketService.ReportOperationStatus.NOT_FOUND) {
            throw MinecraftTicketRefusals.reportNotFound();
        }

        return ResponseEntity.ok(MinecraftTicketProtoMapper.toReportOperationResponse(200, true, successMessage));
    }
}
