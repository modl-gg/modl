package gg.modl.backend.auth.controller;

import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.signin.SecondFactorPolicy;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SupportedLanguages;
import gg.modl.backend.staff.StaffFailures;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.service.StaffLookupCache;
import gg.modl.backend.staff.service.StaffProfileService;
import gg.modl.backend.staff.service.SuperAdminStaffSynthesizer;
import gg.modl.proto.modl.v1.PanelPermissionsResponse;
import gg.modl.proto.modl.v1.PanelProfileResponse;
import gg.modl.proto.modl.v1.PanelUpdateProfileRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_AUTH)
@RequiredArgsConstructor
public class PanelProfileController {
    private final StaffProfileService staffProfileService;
    private final StaffLookupCache staffLookupCache;
    private final PermissionService permissionService;
    private final RoleAuthorization roleAuthorization;
    private final SecondFactorPolicy secondFactorPolicy;

    @GetMapping("/me")
    public ResponseEntity<PanelProfileResponse> getCurrentUser(HttpServletRequest request) {
        AuthSessionData session = RequestUtil.requireSession(request);
        Server server = RequestUtil.getRequestServer(request);

        return ResponseEntity.ok(profile(server, session, staffLookupCache.findByEmail(server, session.getEmail()),
            permissionService.isSuperAdmin(server, session.getEmail())));
    }

    @PatchMapping("/profile")
    public ResponseEntity<PanelProfileResponse> updateProfile(
        HttpServletRequest request,
        @RequestBody PanelUpdateProfileRequest requestData) {

        AuthSessionData session = RequestUtil.requireSession(request);
        Server server = RequestUtil.getRequestServer(request);
        if (requestData.hasUsername()) {
            throw new ForbiddenException("Names are changed in the staff settings");
        }

        Optional<Staff> updated = staffProfileService.updateProfile(server, session.getEmail(),
            requestData.hasLanguage() ? requestData.getLanguage() : null,
            requestData.hasDateFormat() ? requestData.getDateFormat() : null);

        return ResponseEntity.ok(profile(server, session, updated, permissionService.isSuperAdmin(server, session.getEmail())));
    }

    @GetMapping("/permissions")
    public ResponseEntity<PanelPermissionsResponse> getUserPermissions(HttpServletRequest request) {
        String email = RequestUtil.requireSessionEmail(request);

        Server server = RequestUtil.getRequestServer(request);
        List<String> permissions = roleAuthorization.effectivePermissionIds(server, roleAuthorization.panelPerformer(server, email));

        return ResponseEntity.ok(PanelAuthProtoMapper.toPermissionsResponse(permissions));
    }

    private PanelProfileResponse profile(Server server, AuthSessionData session, Optional<Staff> staff, boolean superAdmin) {
        return staff.map(member -> PanelAuthProtoMapper.toProfileResponse(member, roleNameOf(server, member, superAdmin)))
            .or(() -> superAdmin ? Optional.of(profileWithoutRecord(session.getEmail())) : Optional.empty())
            .orElseThrow(StaffFailures::staffNotFound)
            .toBuilder()
            .setSecondFactorState(SignInProtoMapper.toProto(secondFactorPolicy.state(session)))
            .build();
    }

    private String roleNameOf(Server server, Staff staff, boolean superAdmin) {
        return superAdmin ? RoleAuthorization.SUPER_ADMIN_ROLE_NAME : permissionService.effectiveRoleName(server, staff);
    }

    private static PanelProfileResponse profileWithoutRecord(String ownerEmail) {
        return PanelAuthProtoMapper.toSuperAdminProfileResponse(ownerEmail, SuperAdminStaffSynthesizer.SUPER_ADMIN_USERNAME,
            SupportedLanguages.DEFAULT, Staff.DEFAULT_DATE_FORMAT);
    }
}
