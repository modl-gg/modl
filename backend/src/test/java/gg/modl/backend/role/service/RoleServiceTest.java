package gg.modl.backend.role.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.dto.request.ReorderRolesRequest;
import gg.modl.backend.role.dto.request.RoleRequest;
import gg.modl.backend.role.dto.response.RoleResponse;
import gg.modl.backend.role.repository.StaffRoleRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.server.service.ServerTimestampService;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.StaffLookupCache;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.PanelResource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RoleServiceTest {

    private static final RoleAuthorization.PerformerAuthority SUPER_ADMIN =
        new RoleAuthorization.PerformerAuthority("owner@example.com", null, true, true);
    private static final RoleAuthorization.PerformerAuthority RANKED_PERFORMER =
        new RoleAuthorization.PerformerAuthority("performer@example.com", "custom-performer", false, true);

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant SAVED_AT = NOW.minusSeconds(60);

    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
    private final ServerTimestampService timestamps = mock(ServerTimestampService.class);

    @Test
    void defaultTicketRolesIncludeAppealModifyPermission() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = TestServers.server("server", "admin@example.com");

        roleService.createDefaultRoles(server, DefaultPunishmentTypes.getAll());

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository, times(4)).insertIfAbsent(captor.capture());
        for (StaffRole role : captor.getAllValues()) {
            assertFalse(role.getPermissions().stream().anyMatch(PermissionService::isSuperAdminOnly), role.getId());
            if (!"super-admin".equals(role.getId())) {
                assertTrue(role.getPermissions().contains("appeal.modify"), role.getId());
            }
        }
    }

    @Test
    void defaultRolesAreSeededWithoutDescriptions() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = TestServers.server("server", "admin@example.com");

        roleService.createDefaultRoles(server, DefaultPunishmentTypes.getAll());

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository, times(4)).insertIfAbsent(captor.capture());
        assertTrue(captor.getAllValues().stream().allMatch(role -> role.getDescription() == null));
    }

    @Test
    void defaultAdminAndModeratorRolesKeepTaggingAndHidingTickets() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = TestServers.server("server", "admin@example.com");

        roleService.createDefaultRoles(server, DefaultPunishmentTypes.getAll());

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository, times(4)).insertIfAbsent(captor.capture());
        for (StaffRole role : captor.getAllValues()) {
            boolean managesTickets = !"helper".equals(role.getId());
            assertEquals(managesTickets, RoleAuthorization.roleGrants(role, PermissionService.TICKET_MANAGE_TAGS), role.getId());
            assertEquals(managesTickets, RoleAuthorization.roleGrants(role, PermissionService.TICKET_MANAGE_HIDE), role.getId());
        }
    }

    @Test
    void everyDefaultStaffRoleSeesAndAddsTicketNotesExplicitly() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = TestServers.server("server", "admin@example.com");

        roleService.createDefaultRoles(server, DefaultPunishmentTypes.getAll());

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository, times(4)).insertIfAbsent(captor.capture());
        for (StaffRole role : captor.getAllValues()) {
            if (!"super-admin".equals(role.getId())) {
                assertTrue(role.getPermissions().containsAll(
                    List.of(PermissionService.TICKET_VIEW_ALL_NOTES, PermissionService.TICKET_REPLY_ALL_NOTES)), role.getId());
            }
            assertFalse(role.getPermissions().stream().anyMatch(List.of("staff.maintenance", "ticket.delete.all",
                "ticket.manage.subscribe")::contains), role.getId());
        }
    }

    @Test
    void everyDefaultRoleAddsNotesWarnsAndViewsPlayers() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = TestServers.server("server", "admin@example.com");

        roleService.createDefaultRoles(server, DefaultPunishmentTypes.getAll());

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository, times(4)).insertIfAbsent(captor.capture());
        for (StaffRole role : captor.getAllValues()) {
            assertTrue(role.getPermissions().containsAll(
                List.of(PermissionService.PLAYER_NOTE, PermissionService.PLAYER_WARN, PermissionService.PUNISHMENT_VIEW)),
                role.getId());
        }
        StaffRole helper = captor.getAllValues().getLast();
        assertEquals(RoleService.HELPER_ROLE_ID, helper.getId());
        assertFalse(RoleAuthorization.roleGrants(helper, PermissionService.PUNISHMENT_MODIFY_NOTE));
        assertFalse(RoleAuthorization.roleGrants(helper, PermissionService.PUNISHMENT_MODIFY_PARDON));
        assertFalse(helper.getPermissions().stream().anyMatch(id -> id.startsWith(PermissionService.PUNISHMENT_APPLY_PREFIX)));
    }

    @Test
    void updateRolePermissionsRejectsSuperAdminRole() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();

        assertThrows(ForbiddenException.class,
            () -> roleService.updateRolePermissions(server, "super-admin", List.of("ticket.reply.all"), SUPER_ADMIN));
        assertFalse(roleService.updateRolePermissions(server, "custom-super-admin-x", List.of("ticket.reply.all"), SUPER_ADMIN));
        verify(roleRepository, never()).save(any());
    }

    @Test
    void updateRolePermissionsReturnsFalseForMissingRole() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("missing")).thenReturn(Optional.empty());

        assertFalse(roleService.updateRolePermissions(server, "missing", List.of("ticket.reply.all"), SUPER_ADMIN));
        verify(roleRepository, never()).save(any());
    }

    @Test
    void updateRolePermissionsRefusesUnknownPermissionIds() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(customRole("custom-1", "Custom",
            "ticket.reply.all", "ticket.close.all")));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all", "ticket.close.all"));

        ValidationException error = assertThrows(ValidationException.class, () -> roleService.updateRolePermissions(
            server, "custom-1", List.of("ticket.reply.all", "bogus.perm"), SUPER_ADMIN));

        assertEquals("INVALID_ARGUMENT", error.getMachineCode());
        verify(roleRepository, never()).save(any());
        verify(auditor, never()).recordStaffAction(any(), any(), any());
    }

    @Test
    void updateRolePermissionsDropsRetiredPermissionsTheRoleStillHolds() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(customRole("custom-1", "Custom",
            "ticket.reply.all", apply(40))));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all"));

        assertTrue(roleService.updateRolePermissions(server, "custom-1", List.of("ticket.reply.all", apply(40)), SUPER_ADMIN));

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository).save(captor.capture());
        assertEquals(List.of("ticket.reply.all"), captor.getValue().getPermissions());
    }

    @Test
    void updateRolePermissionsRefusesAPermissionThePerformerCannotGrant() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        givenRankedPerformer(permissionService, server, "ticket.reply.all");
        when(roleRepository.findByIdForUpdate("custom-target")).thenReturn(Optional.of(customRole("custom-target", "Target",
            "ticket.reply.all")));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all", "punishment.modify"));

        ForbiddenException error = assertThrows(ForbiddenException.class, () -> roleService.updateRolePermissions(
            server, "custom-target", List.of("ticket.reply.all", "punishment.modify"), RANKED_PERFORMER));

        assertEquals("PERMISSION_DENIED", error.getMachineCode());
        assertTrue(error.getMessage().endsWith("punishment.modify"), error.getMessage());
        verify(roleRepository, never()).save(any());
        verify(realtime, never()).invalidatePanel(any(), any(), any());
    }

    @Test
    void updateRoleRefusesAPermissionThePerformerCannotGrant() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        givenRankedPerformer(permissionService, server, "ticket.reply.all");
        when(roleRepository.findByIdForUpdate("custom-target")).thenReturn(Optional.of(customRole("custom-target", "Target")));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all", "admin.settings.modify"));

        assertThrows(ForbiddenException.class, () -> roleService.updateRole(server, "custom-target",
            new RoleRequest("Target", "", List.of("ticket.reply.all", "admin.settings.modify"), null), RANKED_PERFORMER));

        verify(roleRepository, never()).save(any());
    }

    @Test
    void aPerformerKeepsPermissionsTheRoleAlreadyHoldsEvenWhenTheyCannotGrantThem() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        givenRankedPerformer(permissionService, server, "ticket.reply.all");
        when(roleRepository.findByIdForUpdate("custom-target")).thenReturn(Optional.of(customRole("custom-target", "Target",
            PermissionService.PUNISHMENT_MODIFY)));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of(
            "ticket.reply.all", PermissionService.PUNISHMENT_MODIFY, PermissionService.PUNISHMENT_MODIFY_NOTE));

        assertTrue(roleService.updateRolePermissions(server, "custom-target",
            List.of(PermissionService.PUNISHMENT_MODIFY, PermissionService.PUNISHMENT_MODIFY_NOTE, "ticket.reply.all"),
            RANKED_PERFORMER));

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository).save(captor.capture());
        assertEquals(List.of(PermissionService.PUNISHMENT_MODIFY, PermissionService.PUNISHMENT_MODIFY_NOTE, "ticket.reply.all"),
            captor.getValue().getPermissions());
    }

    @Test
    void creatingARoleWithAPermissionThePerformerCannotGrantIsRefused() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        givenRankedPerformer(permissionService, server, "ticket.reply.all");
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all", "admin.settings.modify"));

        ForbiddenException error = assertThrows(ForbiddenException.class, () -> roleService.createRole(server,
            new RoleRequest("AdminTry", "", List.of("admin.settings.modify"), null), RANKED_PERFORMER));

        assertEquals("PERMISSION_DENIED", error.getMachineCode());
        verify(roleRepository, never()).save(any());
        verify(auditor, never()).recordStaffAction(any(), any(), any());
    }

    @Test
    void creatingARoleWithASuperAdminOnlyPermissionIsRefusedEvenForTheOwner() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all"));

        ForbiddenException error = assertThrows(ForbiddenException.class, () -> roleService.createRole(server,
            new RoleRequest("RollbackTry", "", List.of(PermissionService.ADMIN_AUDIT_ROLLBACK), null), SUPER_ADMIN));

        assertEquals("PERMISSION_DENIED", error.getMachineCode());
        verify(roleRepository, never()).save(any());
    }

    @Test
    void creatingARoleWithAnUnknownPermissionIsRefused() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all"));

        assertThrows(ValidationException.class, () -> roleService.createRole(server,
            new RoleRequest("Typo", "", List.of("ticket.reply.al"), null), SUPER_ADMIN));

        verify(roleRepository, never()).save(any());
    }

    @Test
    void createDefaultRolesWithExplicitTypesGrantsApplyPermissionsForExactlyThoseOrdinals() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        int blacklist = DefaultPunishmentTypes.BLACKLIST_ORDINAL;
        List<PunishmentType> types = List.of(type(blacklist, "Blacklist"), type(40, "Imported Spam"), type(41, "Imported Grief"),
            PunishmentType.builder().name("Unnumbered").build());

        roleService.createDefaultRoles(server, types);

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository, times(4)).insertIfAbsent(captor.capture());
        verify(permissionService, never()).getPunishmentPermissions(any());
        verify(permissionService, never()).getGrantablePermissionIds(any());
        List<String> all = List.of(apply(blacklist), apply(40), apply(41));
        assertEquals(all, applyPermissionsOf(captor.getAllValues(), "super-admin"));
        assertEquals(all, applyPermissionsOf(captor.getAllValues(), "admin"));
        assertEquals(List.of(apply(40), apply(41)), applyPermissionsOf(captor.getAllValues(), "moderator"));
        assertEquals(List.of(), applyPermissionsOf(captor.getAllValues(), RoleService.HELPER_ROLE_ID));
    }

    @Test
    void theReplaceableDefaultRolesAreEverySeededRoleExceptSuperAdmin() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);

        roleService(roleRepository, mock(PermissionService.class)).createDefaultRoles(server(), DefaultPunishmentTypes.getAll());

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository, times(4)).insertIfAbsent(captor.capture());
        assertEquals(RoleService.REPLACEABLE_DEFAULT_ROLE_IDS, captor.getAllValues().stream()
            .map(StaffRole::getId)
            .filter(id -> !RoleAuthorization.isSuperAdminRoleId(id))
            .toList());
    }

    @Test
    void ensuringTheSuperAdminRoleBringsBackNoOtherDefaultRole() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        Server server = server();
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all"));

        roleService(roleRepository, permissionService).ensureSuperAdminRole(server);

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository).insertIfAbsent(captor.capture());
        assertEquals(RoleAuthorization.SUPER_ADMIN_ROLE_ID, captor.getValue().getId());
        assertEquals(List.of("ticket.reply.all"), captor.getValue().getPermissions());
    }

    @Test
    void anEditBasedOnAnOlderVersionOfTheRoleIsRefused() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(customRole("custom-1", "Mods")));

        ConflictException error = assertThrows(ConflictException.class, () -> roleService.updateRole(server, "custom-1",
            new RoleRequest("Moderators", "", List.of(), SAVED_AT.toEpochMilli() - 1), SUPER_ADMIN));

        assertEquals("ROLE_CHANGED", error.getMachineCode());
        verify(roleRepository, never()).save(any());
        verify(auditor, never()).recordStaffAction(any(), any(), any());
    }

    @Test
    void anEditOfTheCurrentVersionIsSavedAndMakesANewVersionEvenWithinTheSameMillisecond() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        StaffRole role = customRole("custom-1", "Mods");
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(role));

        assertTrue(roleService.updateRole(server, "custom-1",
            new RoleRequest("First", "", List.of(), SAVED_AT.toEpochMilli()), SUPER_ADMIN).isPresent());
        assertEquals(NOW, role.getUpdatedAt());
        assertTrue(roleService.updateRole(server, "custom-1",
            new RoleRequest("Second", "", List.of(), NOW.toEpochMilli()), SUPER_ADMIN).isPresent());
        assertEquals(NOW.plusMillis(1), role.getUpdatedAt());
        assertThrows(ConflictException.class, () -> roleService.updateRole(server, "custom-1",
            new RoleRequest("Third", "", List.of(), NOW.toEpochMilli()), SUPER_ADMIN));
    }

    @Test
    void creatingARoleIsAuditedAndRefreshesOpenPanels() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all"));

        RoleResponse created = roleService.createRole(server, new RoleRequest("Trial", "", List.of("ticket.reply.all"), null), SUPER_ADMIN);

        verify(auditor).recordStaffAction(server, SUPER_ADMIN.email(), "Created staff role: Trial");
        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_ROLES, created.id());
        verify(timestamps).updateStaffPermissionsTimestamp(server);
    }

    @Test
    void updatingARoleIsAuditedWithTheRenameAndThePermissionChanges() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(customRole("custom-1", "Mods",
            "ticket.reply.all", "ticket.close.all")));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of(
            "ticket.reply.all", "ticket.close.all", "ticket.view.all", "appeal.modify", "punishment.view"));

        assertTrue(roleService.updateRole(server, "custom-1", new RoleRequest("Moderators", "",
            List.of("ticket.reply.all", "ticket.view.all", "appeal.modify", "punishment.view"), null), SUPER_ADMIN).isPresent());

        verify(auditor).recordStaffAction(server, SUPER_ADMIN.email(), "Updated staff role: Moderators (renamed from Mods; "
            + "added ticket.view.all, appeal.modify, and punishment.view; removed ticket.close.all)");
        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_ROLES, "custom-1");
    }

    @Test
    void anInGamePermissionEditIsAuditedWithThePermissionChanges() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(customRole("custom-1", "Mods",
            "ticket.reply.all", "ticket.close.all")));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of(
            "ticket.reply.all", "ticket.close.all", "ticket.view.all"));

        assertTrue(roleService.updateRolePermissions(server, "custom-1", List.of("ticket.view.all", "ticket.reply.all"), SUPER_ADMIN));

        verify(auditor).recordStaffAction(server, SUPER_ADMIN.email(),
            "Changed the permissions of staff role Mods: added ticket.view.all; removed ticket.close.all");
        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_ROLES, "custom-1");
    }

    @Test
    void anInGamePermissionEditThatChangesNothingIsNotAudited() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(customRole("custom-1", "Mods", "ticket.reply.all")));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of("ticket.reply.all"));

        assertTrue(roleService.updateRolePermissions(server, "custom-1", List.of("ticket.reply.all"), SUPER_ADMIN));

        verify(auditor, never()).recordStaffAction(any(), any(), any());
    }

    @Test
    void anInGamePermissionChangeKeepsPermissionsAddedSinceTheEditorOpened() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(customRole("custom-1", "Triage",
            "ticket.view.all", "ticket.reply.all", "punishment.view", "punishment.modify")));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of(
            "ticket.view.all", "ticket.reply.all", "punishment.view", "punishment.modify", "ticket.close.all"));

        assertTrue(roleService.changeRolePermissions(server, "custom-1",
            RolePermissionChange.of(List.of("ticket.close.all"), List.of("ticket.reply.all")), SUPER_ADMIN));

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository).save(captor.capture());
        assertEquals(List.of("ticket.view.all", "punishment.view", "punishment.modify", "ticket.close.all"),
            captor.getValue().getPermissions());
        verify(auditor).recordStaffAction(server, SUPER_ADMIN.email(),
            "Changed the permissions of staff role Triage: added ticket.close.all; removed ticket.reply.all");
    }

    @Test
    void anInGamePermissionChangeAlreadyMadeElsewhereChangesNothing() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(customRole("custom-1", "Triage",
            "ticket.view.all", "punishment.modify")));
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of(
            "ticket.view.all", "ticket.reply.all", "punishment.modify"));

        assertTrue(roleService.changeRolePermissions(server, "custom-1",
            RolePermissionChange.of(List.of("punishment.modify"), List.of("ticket.reply.all")), SUPER_ADMIN));

        ArgumentCaptor<StaffRole> captor = ArgumentCaptor.forClass(StaffRole.class);
        verify(roleRepository).save(captor.capture());
        assertEquals(List.of("ticket.view.all", "punishment.modify"), captor.getValue().getPermissions());
        verify(auditor, never()).recordStaffAction(any(), any(), any());
    }

    @Test
    void deletingARoleIsAuditedAndRefreshesOpenPanels() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("custom-1")).thenReturn(Optional.of(customRole("custom-1", "Mods")));
        when(roleRepository.deleteById("custom-1")).thenReturn(true);

        assertTrue(roleService.deleteRole(server, "custom-1", SUPER_ADMIN));

        verify(auditor).recordStaffAction(server, SUPER_ADMIN.email(), "Deleted staff role: Mods");
        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_ROLES, "custom-1");
    }

    @Test
    void reorderingRolesIsAuditedForTheRolesWhoseOrderChanged() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        StaffRole mods = customRole("custom-1", "Mods");
        mods.setOrder(4);
        StaffRole trial = customRole("custom-2", "Trial");
        trial.setOrder(5);
        StaffRole helpers = customRole("custom-3", "Helpers");
        helpers.setOrder(6);
        when(roleRepository.findByIds(List.of("custom-1", "custom-2", "custom-3"))).thenReturn(List.of(mods, trial, helpers));

        roleService.reorderRoles(server, new ReorderRolesRequest(List.of(
            new ReorderRolesRequest.RoleOrderItem("custom-1", 5),
            new ReorderRolesRequest.RoleOrderItem("custom-2", 4),
            new ReorderRolesRequest.RoleOrderItem("custom-3", 6))), SUPER_ADMIN);

        verify(roleRepository).updateOrder(Map.of("custom-1", 5, "custom-2", 4, "custom-3", 6));
        verify(auditor).recordStaffAction(server, SUPER_ADMIN.email(), "Reordered staff roles: Mods from 4 to 5 and Trial from 5 to 4");
        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_ROLES, null);
    }

    @Test
    void reorderingToOrderZeroIsRefused() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        RoleService roleService = roleService(roleRepository, mock(PermissionService.class));

        assertThrows(ValidationException.class, () -> roleService.reorderRoles(server(), new ReorderRolesRequest(List.of(
            new ReorderRolesRequest.RoleOrderItem("custom-1", 0))), SUPER_ADMIN));

        verify(roleRepository, never()).updateOrder(any());
        verify(auditor, never()).recordStaffAction(any(), any(), any());
    }

    @Test
    void reorderingTheSuperAdminRoleIsRefused() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        RoleService roleService = roleService(roleRepository, mock(PermissionService.class));

        assertThrows(ForbiddenException.class, () -> roleService.reorderRoles(server(), new ReorderRolesRequest(List.of(
            new ReorderRolesRequest.RoleOrderItem("super-admin", 3))), SUPER_ADMIN));

        verify(roleRepository, never()).updateOrder(any());
        verify(realtime, never()).invalidatePanel(any(), any(), any());
    }

    @Test
    void aRefusedOrMissingRoleChangeIsNeitherAuditedNorPublished() {
        StaffRoleRepository roleRepository = mock(StaffRoleRepository.class);
        PermissionService permissionService = mock(PermissionService.class);
        RoleService roleService = roleService(roleRepository, permissionService);
        Server server = server();
        when(roleRepository.findByIdForUpdate("missing")).thenReturn(Optional.empty());

        assertFalse(roleService.updateRolePermissions(server, "missing", List.of("ticket.reply.all"), SUPER_ADMIN));
        assertFalse(roleService.deleteRole(server, "missing", SUPER_ADMIN));
        assertTrue(roleService.updateRole(server, "missing", new RoleRequest("Missing", "", List.of(), null), SUPER_ADMIN).isEmpty());
        assertThrows(ForbiddenException.class,
            () -> roleService.updateRolePermissions(server, "super-admin", List.of(), RoleAuthorization.PerformerAuthority.unidentified()));

        verify(auditor, never()).recordStaffAction(any(), any(), any());
        verify(realtime, never()).invalidatePanel(any(), any(), any());
    }

    private static PunishmentType type(int ordinal, String name) {
        return PunishmentType.builder().ordinal(ordinal).name(name).build();
    }

    private static String apply(int ordinal) {
        return PermissionService.punishmentApplyPermissionId(ordinal);
    }

    private static List<String> applyPermissionsOf(List<StaffRole> roles, String roleId) {
        return roles.stream()
            .filter(role -> role.getId().equals(roleId))
            .findFirst()
            .orElseThrow()
            .getPermissions().stream()
            .filter(permission -> permission.startsWith(PermissionService.PUNISHMENT_APPLY_PREFIX))
            .toList();
    }

    private static void givenRankedPerformer(PermissionService permissionService, Server server, String... permissions) {
        StaffRole performerRole = StaffRole.builder()
            .id(RANKED_PERFORMER.roleId()).name("Performer").order(2)
            .permissions(new ArrayList<>(List.of(permissions)))
            .build();
        when(permissionService.getRoleById(server, RANKED_PERFORMER.roleId())).thenReturn(Optional.of(performerRole));
        when(permissionService.hasPermission(server, RANKED_PERFORMER.roleId(), PermissionService.ADMIN_STAFF_MANAGE_ROLES))
            .thenReturn(true);
    }

    private static StaffRole customRole(String id, String name, String... permissions) {
        return StaffRole.builder()
            .id(id).name(name).order(5)
            .permissions(new ArrayList<>(List.of(permissions)))
            .updatedAt(SAVED_AT)
            .build();
    }

    private RoleService roleService(StaffRoleRepository roleRepository, PermissionService permissionService) {
        StaffRepository staffRepository = mock(StaffRepository.class);
        return new RoleService(
            roleRepository,
            staffRepository,
            permissionService,
            new RoleAuthorization(permissionService, staffRepository, mock(StaffLookupCache.class)),
            mock(RankLocks.class),
            timestamps,
            realtime,
            auditor,
            new ImmediateUnitOfWork(),
            Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Server server() {
        Server server = TestServers.server("server", "admin@example.com");
        server.setId("server-id");
        return server;
    }
}
