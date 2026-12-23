package gg.modl.backend.staff.controller;

import static gg.modl.backend.infrastructure.proto.ProtoValidationSupport.error;
import static gg.modl.backend.infrastructure.proto.ProtoValidationSupport.optionalString;

import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.StaffFailures;
import gg.modl.backend.staff.dto.response.MinecraftStaffPermissionsResponse;
import gg.modl.backend.staff.dto.response.MinecraftStaffSummaryResponse;
import gg.modl.backend.staff.service.MinecraftStaffService;
import gg.modl.proto.modl.v1.ApiError;
import gg.modl.proto.modl.v1.MinecraftStaffOperationResponse;
import gg.modl.proto.modl.v1.MinecraftUpdateStaffRoleRequest;
import gg.modl.proto.modl.v1.StaffDisconnectRequest;
import gg.modl.proto.modl.v1.StaffListResponse;
import gg.modl.proto.modl.v1.StaffPermissionsListResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV3.PREFIX_MINECRAFT + "/staff")
@RequiredArgsConstructor
public class MinecraftStaffV3Controller {
    private final MinecraftStaffService staffService;
    private final RoleAuthorization roleAuthorization;

    @GetMapping(produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public ResponseEntity<StaffListResponse> getAllStaff(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        List<MinecraftStaffSummaryResponse> staffList = staffService.getMinecraftStaffSummary(server);

        return ResponseEntity.ok(MinecraftStaffProtoMapper.toStaffListResponse(staffList));
    }

    @GetMapping(
        value = "/permissions",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<StaffPermissionsListResponse> getStaffPermissions(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        List<MinecraftStaffPermissionsResponse> staffList = staffService.getMinecraftStaffPermissions(server);

        return ResponseEntity.ok(MinecraftStaffProtoMapper.toStaffPermissionsListResponse(staffList));
    }

    @PutMapping(
        value = "/{id}/role",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<?> updateStaffRole(
        @PathVariable String id,
        @RequestBody @Valid MinecraftUpdateStaffRoleRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        RoleAuthorization.PerformerAuthority performer = roleAuthorization.minecraftIssuerPerformer(server,
            MinecraftIssuer.of(optionalString(request.hasIssuerId(), request.getIssuerId()), request.getConsole()));

        if (!staffService.updateMinecraftStaffRole(server, id, request.getRole(), performer)) {
            return staffMemberNotFound();
        }

        return operationSucceeded();
    }

    @PostMapping(
        value = "/disconnect",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<?> staffDisconnect(
        @RequestBody @Valid StaffDisconnectRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);

        if (!staffService.markStaffDisconnected(server, request.getMinecraftUuid())) {
            return staffMemberNotFound();
        }

        return operationSucceeded();
    }

    private static ResponseEntity<MinecraftStaffOperationResponse> operationSucceeded() {
        return ResponseEntity.ok()
            .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
            .body(MinecraftStaffOperationResponse.newBuilder()
                .setStatus(HttpStatus.OK.value())
                .setSuccess(true)
                .build());
    }

    private static ResponseEntity<ApiError> staffMemberNotFound() {
        return error(HttpStatus.NOT_FOUND, StaffFailures.STAFF_NOT_FOUND, StaffFailures.STAFF_NOT_FOUND_MESSAGE);
    }
}
