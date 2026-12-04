package gg.modl.backend.role.controller;

import gg.modl.backend.support.TestServers;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.role.service.RoleService;
import gg.modl.backend.server.data.Server;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MinecraftRolesControllerTest {
    private RoleService roleService;
    private RoleAuthorization roleAuthorization;
    private MockMvc mockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        roleService = mock(RoleService.class);
        roleAuthorization = mock(RoleAuthorization.class);
        server = TestServers.server("Demo", "admin@example.com");
        when(roleAuthorization.minecraftIssuerPerformer(any(), any()))
            .thenReturn(RoleAuthorization.PerformerAuthority.unidentified());

        mockMvc = MockMvcBuilders
            .standaloneSetup(new MinecraftRolesController(roleService, roleAuthorization, mock(PermissionService.class)))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .defaultRequest(patch("/").requestAttr(RequestAttribute.SERVER, server))
            .build();
    }

    @Test
    void updateRolePermissionsUsesMinecraftSyncService() throws Exception {
        when(roleService.updateRolePermissions(
                eq(server), eq("role-1"), eq(List.of("ticket.reply.all")), any()))
            .thenReturn(true);

        mockMvc.perform(patch(RESTMappingV1.MINECRAFT_ROLES + "/role-1/permissions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"permissions\":[\"ticket.reply.all\"],\"issuerId\":\"staff-admin\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value(200))
            .andExpect(jsonPath("$.success").value(true));

        verify(roleService).updateRolePermissions(
            eq(server), eq("role-1"), eq(List.of("ticket.reply.all")), any());
    }

    @Test
    void updateRolePermissionsReturnsNotFoundForMissingRole() throws Exception {
        when(roleService.updateRolePermissions(
                eq(server), eq("missing"), eq(List.of("ticket.reply.all")), any()))
            .thenReturn(false);

        mockMvc.perform(patch(RESTMappingV1.MINECRAFT_ROLES + "/missing/permissions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"permissions\":[\"ticket.reply.all\"],\"issuerId\":\"staff-admin\"}"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void getRoleAnswersAMissingRoleWithTheNotFoundCode() throws Exception {
        when(roleService.getRoleById(server, "missing")).thenReturn(Optional.empty());

        mockMvc.perform(get(RESTMappingV1.MINECRAFT_ROLES + "/missing"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.code").value("NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("Role not found"));
    }
}
