package gg.modl.backend.staff.controller;

import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.StaffFailures;
import gg.modl.backend.staff.dto.request.AssignMinecraftPlayerRequest;
import gg.modl.backend.staff.dto.request.InviteStaffRequest;
import gg.modl.backend.staff.dto.response.InviteResultResponse;
import gg.modl.backend.staff.service.InvitationService;
import gg.modl.backend.staff.service.MinecraftStaffService;
import gg.modl.backend.staff.service.StaffRenameService;
import gg.modl.backend.staff.service.StaffService;
import gg.modl.proto.modl.v1.PanelStaffListResponse;
import gg.modl.proto.modl.v1.RenameStaffRequest;
import gg.modl.proto.modl.v1.StaffMutationResponse;
import gg.modl.proto.modl.v1.UpdateStaffRoleRequest;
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
    private final StaffRenameService staffRenameService;
    private final MinecraftStaffService minecraftStaffService;
    private final InvitationService invitationService;
    private final RoleAuthorization roleAuthorization;

    @GetMapping
    public ResponseEntity<PanelStaffListResponse> getAllStaff(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        RoleAuthorization.PerformerAuthority performer =
            roleAuthorization.panelPerformer(server, RequestUtil.getSessionEmail(request));
        return ResponseEntity.ok(PanelStaffProtoMapper.toStaffListResponse(staffService.getStaffForPanel(server, performer)));
    }

    @PatchMapping("/{id}/role")
    public ResponseEntity<StaffMutationResponse> updateStaffRole(
        @PathVariable String id,
        @RequestBody UpdateStaffRoleRequest roleRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        RoleAuthorization.PerformerAuthority performer =
            roleAuthorization.panelPerformer(server, RequestUtil.getSessionEmail(request));

        return staffService.updateStaffRole(server, id, roleRequest.getRole(), performer)
            .map(staff -> ResponseEntity.ok(PanelStaffProtoMapper.toStaffMutationResponse("Role updated successfully.", staff)))
            .orElseThrow(StaffFailures::staffNotFound);
    }

    @PatchMapping("/{email}/username")
    public ResponseEntity<StaffMutationResponse> renameStaff(
        @PathVariable String email,
        @RequestBody RenameStaffRequest renameRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        RoleAuthorization.PerformerAuthority performer =
            roleAuthorization.panelPerformer(server, RequestUtil.getSessionEmail(request));

        return staffRenameService.rename(server, email, renameRequest.getUsername(), performer)
            .map(staff -> ResponseEntity.ok(PanelStaffProtoMapper.toStaffMutationResponse("Name changed successfully.", staff)))
            .orElseThrow(StaffFailures::staffNotFound);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<StaffMutationResponse> deleteStaff(
        @PathVariable String id,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        RoleAuthorization.PerformerAuthority performer =
            roleAuthorization.panelPerformer(server, RequestUtil.getSessionEmail(request));

        if (!staffService.deleteStaff(server, id, performer)) {
            throw StaffFailures.staffNotFound();
        }
        return ResponseEntity.ok(PanelStaffProtoMapper.toStaffMutationResponse("Removed successfully.", null));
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
            .map(result -> ResponseEntity.ok(PanelStaffProtoMapper.toInviteResultResponse(result)))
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
        String message = clearing
            ? "Minecraft player assignment cleared successfully"
            : "Minecraft player assigned successfully";
        return minecraftStaffService.assignMinecraftPlayer(server, email, mappedRequest, performer)
            .map(staff -> ResponseEntity.ok(PanelStaffProtoMapper.toStaffMutationResponse(message, staff)))
            .orElseThrow(StaffFailures::staffNotFound);
    }
}
