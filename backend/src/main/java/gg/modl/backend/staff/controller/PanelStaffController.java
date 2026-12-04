package gg.modl.backend.staff.controller;

import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.dto.request.AssignMinecraftPlayerRequest;
import gg.modl.backend.staff.dto.request.InviteStaffRequest;
import gg.modl.backend.staff.dto.response.InviteResultResponse;
import gg.modl.backend.staff.service.InvitationService;
import gg.modl.backend.staff.service.MinecraftStaffService;
import gg.modl.backend.staff.service.StaffService;
import gg.modl.proto.modl.v1.PanelResource;
import gg.modl.proto.modl.v1.PanelStaffListResponse;
import gg.modl.proto.modl.v1.StaffMutationResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_STAFF)
@RequiresPanelPermission(PermissionService.ADMIN_STAFF_MANAGE_MEMBERS)
@RequiredArgsConstructor
public class PanelStaffController {
    private final StaffService staffService;
    private final MinecraftStaffService minecraftStaffService;
    private final InvitationService invitationService;
    private final RoleAuthorization roleAuthorization;
    private final RealtimeEventPublisher realtimeEventPublisher;

    @GetMapping
    public ResponseEntity<PanelStaffListResponse> getAllStaff(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return ResponseEntity.ok(PanelStaffProtoMapper.toStaffListResponse(staffService.getAllStaff(server)));
    }

    @PatchMapping("/{id}/role")
    public ResponseEntity<StaffMutationResponse> updateStaffRole(
        @PathVariable String id,
        @RequestBody gg.modl.proto.modl.v1.UpdateStaffRoleRequest roleRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        RoleAuthorization.PerformerAuthority performer =
            roleAuthorization.panelPerformer(server, RequestUtil.getSessionEmail(request));

        return staffService.updateStaffRole(server, id, roleRequest.getRole(), performer)
            .map(staff -> {
                invalidateStaff(server);
                return ResponseEntity.ok(
                    PanelStaffProtoMapper.toStaffMutationResponse("Role updated successfully.", staff));
            })
            .orElseThrow(PanelStaffController::staffNotFound);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<StaffMutationResponse> deleteStaff(
        @PathVariable String id,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        RoleAuthorization.PerformerAuthority performer =
            roleAuthorization.panelPerformer(server, RequestUtil.getSessionEmail(request));

        boolean deleted = staffService.deleteStaff(server, id, performer);
        if (deleted) {
            invalidateStaff(server);
            return ResponseEntity.ok(
                PanelStaffProtoMapper.toStaffMutationResponse("Removed successfully.", null));
        }
        throw staffNotFound();
    }

    @PostMapping("/invite")
    public ResponseEntity<gg.modl.proto.modl.v1.InviteResultResponse> inviteStaff(
        @RequestBody gg.modl.proto.modl.v1.InviteStaffRequest inviteRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        RoleAuthorization.PerformerAuthority performer =
            roleAuthorization.panelPerformer(server, RequestUtil.requireSessionEmail(request));

        InviteStaffRequest mappedRequest = PanelStaffProtoMapper.toInviteStaffRequest(inviteRequest);
        InviteResultResponse result = invitationService.sendInvitations(server, mappedRequest, performer);

        invalidateStaff(server);
        HttpStatus status = result.failed().isEmpty() ? HttpStatus.CREATED : HttpStatus.MULTI_STATUS;
        return ResponseEntity.status(status).body(PanelStaffProtoMapper.toInviteResultResponse(result));
    }

    @PostMapping("/invitations/{id}/resend")
    public ResponseEntity<gg.modl.proto.modl.v1.InviteResultResponse> resendInvitation(
        @PathVariable String id,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        RoleAuthorization.PerformerAuthority performer =
            roleAuthorization.panelPerformer(server, RequestUtil.requireSessionEmail(request));

        return invitationService.resendInvitation(server, id, performer)
            .map(result -> {
                invalidateStaff(server);
                return ResponseEntity.ok(PanelStaffProtoMapper.toInviteResultResponse(result));
            })
            .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
    }

    @PatchMapping("/{email}/minecraft-player")
    public ResponseEntity<StaffMutationResponse> assignMinecraftPlayer(
        @PathVariable String email,
        @RequestBody gg.modl.proto.modl.v1.AssignMinecraftPlayerRequest assignRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        RoleAuthorization.PerformerAuthority performer =
            roleAuthorization.panelPerformer(server, RequestUtil.getSessionEmail(request));

        boolean clearing = !assignRequest.hasMinecraftUuid() && !assignRequest.hasMinecraftUsername();
        AssignMinecraftPlayerRequest mappedRequest = PanelStaffProtoMapper.toAssignMinecraftPlayerRequest(assignRequest);
        return minecraftStaffService.assignMinecraftPlayer(server, email, mappedRequest, performer)
            .map(staff -> {
                invalidateStaff(server);
                String message = clearing
                    ? "Minecraft player assignment cleared successfully"
                    : "Minecraft player assigned successfully";
                return ResponseEntity.ok(PanelStaffProtoMapper.toStaffMutationResponse(message, staff));
            })
            .orElseThrow(PanelStaffController::staffNotFound);
    }

    private static ResourceNotFoundException staffNotFound() {
        return new ResourceNotFoundException("Staff member not found");
    }

    private void invalidateStaff(Server server) {
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_STAFF);
    }

}
