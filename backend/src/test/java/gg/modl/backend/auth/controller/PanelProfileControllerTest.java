package gg.modl.backend.auth.controller;

import static gg.modl.proto.modl.v1.SecondFactorState.SECOND_FACTOR_STATE_ENROLLMENT_REQUIRED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.signin.SecondFactorPolicy;
import gg.modl.backend.auth.signin.SecondFactorState;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.service.StaffLookupCache;
import gg.modl.backend.staff.service.StaffProfileService;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.PanelProfileResponse;
import gg.modl.proto.modl.v1.PanelUpdateProfileRequest;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class PanelProfileControllerTest {
    private static final String OWNER = "owner@example.com";
    private static final String STAFF = "staff@example.com";

    private final Server server = TestServers.server("Alpha", OWNER);
    private final StaffProfileService profiles = mock(StaffProfileService.class);
    private final StaffLookupCache staffLookup = mock(StaffLookupCache.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final SecondFactorPolicy secondFactorPolicy = mock(SecondFactorPolicy.class);
    private final PanelProfileController controller = new PanelProfileController(profiles, staffLookup, permissions,
        mock(RoleAuthorization.class), secondFactorPolicy);

    @BeforeEach
    void aSessionWithoutItsRequiredSecondFactor() {
        when(permissions.isSuperAdmin(server, OWNER)).thenReturn(true);
        when(secondFactorPolicy.state(any(AuthSessionData.class))).thenReturn(SecondFactorState.ENROLLMENT_REQUIRED);
    }

    @Test
    void savingAProfileAnswersWhatReadingItAnswers() {
        Staff staff = Staff.builder().id("staff-1").email(STAFF).username("Nova").language("de").roleId("moderator").build();
        when(permissions.effectiveRoleName(server, staff)).thenReturn("Moderator");
        when(staffLookup.findByEmail(server, STAFF)).thenReturn(Optional.of(staff));
        when(profiles.updateProfile(server, STAFF, "de", null)).thenReturn(Optional.of(staff));

        PanelProfileResponse saved = controller.updateProfile(request(STAFF),
            PanelUpdateProfileRequest.newBuilder().setLanguage("de").build()).getBody();

        assertEquals(controller.getCurrentUser(request(STAFF)).getBody(), saved);
        assertEquals("Moderator", saved.getRole());
        assertEquals("de", saved.getLanguage());
        assertEquals(SECOND_FACTOR_STATE_ENROLLMENT_REQUIRED, saved.getSecondFactorState());
    }

    @Test
    void aNameIsNotChangedInTheProfile() {
        assertThrows(ForbiddenException.class, () -> controller.updateProfile(request(STAFF),
            PanelUpdateProfileRequest.newBuilder().setUsername("Nova").setLanguage("de").build()));

        verifyNoInteractions(profiles);
    }

    @Test
    void anOwnerWithoutAStaffRecordGetsTheSameProfileFromBoth() {
        PanelProfileResponse saved = controller.updateProfile(request(OWNER), PanelUpdateProfileRequest.getDefaultInstance()).getBody();

        assertEquals(controller.getCurrentUser(request(OWNER)).getBody(), saved);
        assertEquals(OWNER, saved.getEmail());
        assertEquals("Admin", saved.getUsername());
        assertEquals("Super Admin", saved.getRole());
        assertEquals(SECOND_FACTOR_STATE_ENROLLMENT_REQUIRED, saved.getSecondFactorState());
    }

    @Test
    void anAccountWithoutAStaffRecordIsNotFound() {
        ResourceNotFoundException saving = assertThrows(ResourceNotFoundException.class,
            () -> controller.updateProfile(request(STAFF), PanelUpdateProfileRequest.getDefaultInstance()));
        ResourceNotFoundException reading = assertThrows(ResourceNotFoundException.class, () -> controller.getCurrentUser(request(STAFF)));

        assertEquals("STAFF_NOT_FOUND", saving.getMachineCode());
        assertEquals("STAFF_NOT_FOUND", reading.getMachineCode());
    }

    private MockHttpServletRequest request(String email) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION,
            new AuthSessionData("session-1", email, Instant.now(), Instant.now(), AuthMethod.EMAIL_CODE, false));
        return request;
    }
}
