package gg.modl.backend.staff.controller;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.dto.response.MinecraftStaffPermissionsResponse;
import gg.modl.backend.staff.dto.response.MinecraftStaffSummaryResponse;
import gg.modl.backend.staff.service.MinecraftStaffService;
import jakarta.servlet.http.HttpServletRequest;
import gg.modl.backend.infrastructure.validation.RegExpConstants;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.MINECRAFT_STAFF)
@RequiredArgsConstructor
public class MinecraftStaffController {
    private static final String STAFF_NOT_FOUND = "Staff member not found";

    private final MinecraftStaffService staffService;
    private final RoleAuthorization roleAuthorization;

    @GetMapping
    public ResponseEntity<Map<String, Object>> getAllStaff(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        List<MinecraftStaffSummaryResponse> staffList = staffService.getMinecraftStaffSummary(server);

        return ResponseEntity.ok(Map.of(
            "status", 200,
            "staff", staffList
        ));
    }

    @GetMapping("/permissions")
    public ResponseEntity<Map<String, Object>> getStaffPermissions(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        List<MinecraftStaffPermissionsResponse> staffList = staffService.getMinecraftStaffPermissions(server);

        return ResponseEntity.ok(Map.of(
            "status", 200,
            "data", Map.of("staff", staffList)
        ));
    }

    @PatchMapping("/{id}/role")
    public ResponseEntity<Map<String, Object>> updateStaffRole(
        @PathVariable String id,
        @RequestBody @Valid UpdateRoleRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        RoleAuthorization.PerformerAuthority performer = roleAuthorization.minecraftIssuerPerformer(server,
            MinecraftIssuer.of(request.issuerId(), request.console()));

        if (!staffService.updateMinecraftStaffRole(server, id, request.role(), performer)) {
            throw new ResourceNotFoundException(STAFF_NOT_FOUND);
        }

        return ResponseEntity.ok(Map.of(
            "status", 200,
            "success", true
        ));
    }

    @PostMapping("/disconnect")
    public ResponseEntity<Map<String, Object>> staffDisconnect(
        @RequestBody @Valid StaffDisconnectRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);

        if (!staffService.markStaffDisconnected(server, request.minecraftUuid())) {
            throw new ResourceNotFoundException(STAFF_NOT_FOUND);
        }

        return ResponseEntity.ok(Map.of(
            "status", 200,
            "success", true
        ));
    }

    public record UpdateRoleRequest(
        @NotBlank @Size(max = RequestValidationLimits.STAFF_ROLE_MAX_LENGTH) String role,
        @Nullable @Size(max = RequestValidationLimits.PLAYER_ISSUER_ID_MAX_LENGTH) String issuerId,
        @Nullable Boolean console
    ) {}

    public record StaffDisconnectRequest(
        @NotBlank @Pattern(regexp = RegExpConstants.UUID) String minecraftUuid
    ) {}
}
