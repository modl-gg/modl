package gg.modl.backend.role.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.repository.StaffRoleRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.TestServers;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PermissionServiceTest {

    @Test
    void hasPermissionResolvesRoleByIdNotName() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService service = newService(roleRepository);
        Server server = server();
        StaffRole role = role("custom-1", "Support", 5, List.of("ticket.view.all"));
        when(roleRepository.findById("custom-1")).thenReturn(Optional.of(role));

        assertTrue(service.hasPermission(server, "custom-1", "ticket.view.all"));
        assertFalse(service.hasPermission(server, "custom-1", "admin.staff.manage"));
        verify(roleRepository, never()).findByNameIgnoreCase(any());
    }

    @Test
    void permissionsWithoutAnEffectAreGoneAndTicketNotePermissionsStandAlone() {
        PermissionService service = newService(mock(StaffRoleRepository.class));
        List<String> ids = service.getBasePermissions().stream().map(permission -> permission.id()).toList();

        assertFalse(ids.contains("staff.maintenance"));
        assertFalse(ids.contains("ticket.delete.all"));
        assertFalse(ids.contains("ticket.manage.subscribe"));
        assertTrue(ids.contains("admin.settings.view.storage"));
        assertTrue(ids.contains("admin.settings.modify.storage"));
        assertTrue(service.getBasePermissions().stream()
            .filter(permission -> PermissionService.NOT_IMPLIED_BY_PARENT.contains(permission.id()))
            .allMatch(permission -> permission.parentId() == null));
        assertEquals(2, service.getBasePermissions().stream()
            .filter(permission -> PermissionService.NOT_IMPLIED_BY_PARENT.contains(permission.id())).count());
    }

    @Test
    void thePlayerCategoryHoldsThreeIndependentPermissions() {
        PermissionService service = newService(mock(StaffRoleRepository.class));

        assertEquals("Player Permissions", service.getPermissionCategories().get("player"));
        assertEquals(List.of("player.note", "player.warn", "replay.share"), service.getBasePermissions().stream()
            .filter(permission -> "player".equals(permission.category()))
            .map(permission -> permission.id())
            .toList());
        assertTrue(service.getBasePermissions().stream()
            .filter(permission -> "player".equals(permission.category()))
            .allMatch(permission -> permission.parentId() == null && !permission.superAdminOnly()));
        assertFalse(RoleAuthorization.roleGrants(role("mod", "Mod", 2, List.of("punishment.modify")), "player.note"));
        assertFalse(RoleAuthorization.roleGrants(role("noter", "Noter", 2, List.of("player.note")), "player.warn"));
    }

    @Test
    void voicePermissionsStandAloneAndOnlySuperAdminHoldsThemByDefault() {
        PermissionService service = newService(mock(StaffRoleRepository.class));
        List<String> voicePermissions = List.of(PermissionService.VOICE_LISTEN, PermissionService.VOICE_CAPTURE,
            PermissionService.VOICE_WATCH, PermissionService.VOICE_SHARE, PermissionService.STAFF_VOICELOGS);

        assertEquals("Voice Permissions", service.getPermissionCategories().get("voice"));
        assertEquals(voicePermissions.subList(0, 4), service.getBasePermissions().stream()
            .filter(permission -> "voice".equals(permission.category()))
            .map(permission -> permission.id())
            .toList());
        assertTrue(service.getBasePermissions().stream()
            .filter(permission -> voicePermissions.contains(permission.id()))
            .allMatch(permission -> permission.parentId() == null && !permission.superAdminOnly()));
        assertEquals("staff", service.getBasePermissions().stream()
            .filter(permission -> PermissionService.STAFF_VOICELOGS.equals(permission.id()))
            .map(permission -> permission.category())
            .findFirst().orElseThrow());
        StaffRole everythingElse = role("broad", "Broad", 2, List.of("admin.settings.modify", "admin.staff.manage",
            "punishment.modify", "ticket.manage", "staff.chatlogs", "replay.share"));
        assertTrue(voicePermissions.stream().noneMatch(permission -> RoleAuthorization.roleGrants(everythingElse, permission)));
        StaffRole superAdmin = role(RoleAuthorization.SUPER_ADMIN_ROLE_ID, "Super Admin", 0, List.of());
        assertTrue(voicePermissions.stream().allMatch(permission -> RoleAuthorization.roleGrants(superAdmin, permission)));
    }

    @Test
    void anApplyPermissionOfADeletedTypeNoLongerCounts() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PunishmentTypeService types = mock(PunishmentTypeService.class);
        PermissionService service = new PermissionService(roleRepository, types, mock(StaffRepository.class));
        Server server = server();
        when(roleRepository.findById("custom-1")).thenReturn(Optional.of(role("custom-1", "Griefing", 5, List.of("punishment.apply.20"))));
        when(types.getPunishmentTypes(server)).thenReturn(List.of(PunishmentType.builder().name("Griefing").ordinal(20).build()));
        assertTrue(service.hasAnyPermissionWithPrefix(server, "custom-1", PermissionService.PUNISHMENT_APPLY_PREFIX));

        when(types.getPunishmentTypes(server)).thenReturn(List.of());
        service.evictPermissionCache();

        assertFalse(service.hasAnyPermissionWithPrefix(server, "custom-1", PermissionService.PUNISHMENT_APPLY_PREFIX));
    }

    @Test
    void settingsAndTicketPrefixesMatchHeldAndImpliedPermissions() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService service = newService(roleRepository);
        Server server = server();
        when(roleRepository.findById("custom-1")).thenReturn(Optional.of(role("custom-1", "Support", 5, List.of("ticket.view.all"))));
        when(roleRepository.findById("custom-2")).thenReturn(Optional.of(role("custom-2", "Settings", 6, List.of("admin.settings.view"))));

        assertTrue(service.hasAnyPermissionWithPrefix(server, "custom-1", "ticket.view."));
        assertFalse(service.hasAnyPermissionWithPrefix(server, "custom-1", "admin.settings.view."));
        assertTrue(service.hasAnyPermissionWithPrefix(server, "custom-2", "admin.settings.view."));
        assertFalse(service.hasAnyPermissionWithPrefix(server, "custom-2", "ticket.view."));
    }

    @Test
    void hierarchicalPermissionStillMatches() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService service = newService(roleRepository);
        Server server = server();
        when(roleRepository.findById("admin"))
            .thenReturn(Optional.of(role("admin", "Admin", 1, List.of("admin.staff.manage"))));

        assertTrue(service.hasPermission(server, "admin", "admin.staff.manage.members"));
    }

    @Test
    void resolveRoleNameReturnsCurrentNameAndFallsBackToId() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService service = newService(roleRepository);
        Server server = server();
        when(roleRepository.findById("custom-1")).thenReturn(Optional.of(role("custom-1", "Support", 5, List.of())));
        when(roleRepository.findById("ghost")).thenReturn(Optional.empty());

        assertEquals("Support", service.resolveRoleName(server, "custom-1"));
        assertEquals("ghost", service.resolveRoleName(server, "ghost"));
        assertEquals("", service.resolveRoleName(server, null));
    }

    @Test
    void resolveRoleNamesBuildsIdToNameMap() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService service = newService(roleRepository);
        Server server = server();
        when(roleRepository.findByIds(Set.of("admin", "helper")))
            .thenReturn(List.of(role("admin", "Admin", 1, List.of()), role("helper", "Helper", 3, List.of())));

        Map<String, String> names = service.resolveRoleNames(server, List.of("admin", "helper", "admin"));
        assertEquals("Admin", names.get("admin"));
        assertEquals("Helper", names.get("helper"));
    }

    @Test
    void superAdminOnlyPermissionsAreExcludedFromTheGrantableCatalog() {
        PermissionService service = newService(mock(StaffRoleRepository.class));
        Server server = server();

        List<String> all = service.getAllPermissionIds(server);
        List<String> grantable = service.getGrantablePermissionIds(server);

        assertTrue(all.containsAll(PermissionService.superAdminOnlyPermissionIds()));
        assertTrue(PermissionService.superAdminOnlyPermissionIds().stream().noneMatch(grantable::contains));
        assertTrue(PermissionService.isSuperAdminOnly(PermissionService.ADMIN_AUDIT_ROLLBACK));
        assertFalse(PermissionService.isSuperAdminOnly(PermissionService.ADMIN_SETTINGS_VIEW));
    }

    private PermissionService newService(StaffRoleRepository roleRepository) {
        return new PermissionService(roleRepository, mock(PunishmentTypeService.class), mock(StaffRepository.class));
    }

    private StaffRole role(String id, String name, int order, List<String> permissions) {
        return StaffRole.builder().id(id).name(name).order(order).permissions(permissions).build();
    }

    private Server server() {
        Server server = TestServers.server("Server", "owner@example.com");
        server.setId("server-id");
        return server;
    }
}
