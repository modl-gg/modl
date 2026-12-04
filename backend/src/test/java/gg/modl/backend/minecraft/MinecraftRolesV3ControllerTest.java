package gg.modl.backend.minecraft;

import com.google.protobuf.Timestamp;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.backend.support.TestServers;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoValidationAdvice;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.role.controller.MinecraftRolesController;
import gg.modl.backend.role.controller.MinecraftRolesV3Controller;
import gg.modl.backend.role.data.Permission;
import gg.modl.backend.role.dto.response.RoleResponse;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.role.service.RolePermissionChange;
import gg.modl.backend.role.service.RoleService;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.ApiError;
import gg.modl.proto.modl.v1.MinecraftRoleDetailResponse;
import gg.modl.proto.modl.v1.MinecraftPermission;
import gg.modl.proto.modl.v1.MinecraftRoleListResponse;
import gg.modl.proto.modl.v1.MinecraftRoleMutationResponse;
import gg.modl.proto.modl.v1.UpdateRolePermissionsRequest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;

class MinecraftRolesV3ControllerTest {
    private static final String ISSUER = "staff-admin";

    private RoleService roleService;
    private RoleAuthorization roleAuthorization;
    private PermissionService permissionService;
    private MockMvc v3MockMvc;
    private MockMvc v1MockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        roleService = mock(RoleService.class);
        roleAuthorization = mock(RoleAuthorization.class);
        permissionService = mock(PermissionService.class);
        when(roleAuthorization.minecraftIssuerPerformer(any(), any()))
            .thenReturn(RoleAuthorization.PerformerAuthority.unidentified());
        server = TestServers.server("Demo", "admin@example.com");

        v3MockMvc = MockMvcBuilders.standaloneSetup(new MinecraftRolesV3Controller(roleService, roleAuthorization, permissionService))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()), new ProtoValidationAdvice())
            .setMessageConverters(new ProtoBinaryHttpMessageConverter(), new ProtoJsonHttpMessageConverter())
            .defaultRequest(get("/").requestAttr(RequestAttribute.SERVER, server))
            .build();

        v1MockMvc = MockMvcBuilders.standaloneSetup(new MinecraftRolesController(roleService, roleAuthorization, permissionService))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .defaultRequest(get("/").requestAttr(RequestAttribute.SERVER, server))
            .build();
    }

    @Test
    void v3RoleListReturnsBinaryResponseMappedFromRoleService() throws Exception {
        when(roleService.getAllRoles(server)).thenReturn(List.of(
            new RoleResponse(
                "admin",
                "Admin",
                "Full access",
                List.of("modl.roles.view", "modl.roles.edit"),
                true,
                1,
                3,
                Instant.ofEpochMilli(1_700_000_000_123L),
                Instant.ofEpochMilli(1_700_100_000_456L)
            ),
            new RoleResponse(
                "helper",
                "Helper",
                null,
                null,
                false,
                2,
                0,
                null,
                null
            )
        ));

        MvcResult result = v3MockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/roles")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        MinecraftRoleListResponse response = MinecraftRoleListResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(200, response.getStatus());
        assertEquals(2, response.getRolesCount());
        assertEquals("admin", response.getRoles(0).getId());
        assertEquals("Admin", response.getRoles(0).getName());
        assertEquals("Full access", response.getRoles(0).getDescription());
        assertEquals(List.of("modl.roles.view", "modl.roles.edit"), response.getRoles(0).getPermissionsList());
        assertTrue(response.getRoles(0).getIsDefault());
        assertEquals(1, response.getRoles(0).getOrder());
        assertEquals(Timestamp.newBuilder().setSeconds(1_700_000_000L).setNanos(123_000_000).build(), response.getRoles(0).getCreatedAt());
        assertEquals(Timestamp.newBuilder().setSeconds(1_700_100_000L).setNanos(456_000_000).build(), response.getRoles(0).getUpdatedAt());
        assertEquals("", response.getRoles(1).getDescription());
        assertEquals(0, response.getRoles(1).getPermissionsCount());
        assertFalse(response.getRoles(1).getIsDefault());
        assertFalse(response.getRoles(1).hasCreatedAt());
        assertFalse(response.getRoles(1).hasUpdatedAt());
        verify(roleService).getAllRoles(same(server));
    }

    @Test
    void v3RoleListCarriesTheBackendPermissionCatalog() throws Exception {
        when(permissionService.getAllPermissions(server)).thenReturn(catalog());

        MvcResult result = v3MockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/roles")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andReturn();

        List<MinecraftPermission> sent = MinecraftRoleListResponse.parseFrom(result.getResponse().getContentAsByteArray())
            .getPermissionCatalogList();
        assertEquals(List.of(PermissionService.PUNISHMENT_MODIFY, PermissionService.PUNISHMENT_MODIFY_PARDON,
            PermissionService.TICKET_REPLY_ALL_NOTES, PermissionService.ADMIN_AUDIT_ROLLBACK),
            sent.stream().map(MinecraftPermission::getId).toList());
        assertEquals("Pardon Punishments", sent.get(1).getName());
        assertEquals("punishment", sent.get(1).getCategory());
        assertEquals(PermissionService.PUNISHMENT_MODIFY, sent.get(1).getParentId());
        assertFalse(sent.get(0).hasParentId());
        assertFalse(sent.get(2).hasParentId());
        assertFalse(sent.get(1).getSuperAdminOnly());
        assertTrue(sent.get(3).getSuperAdminOnly());
    }

    @Test
    void v1RoleListCarriesTheSamePermissionCatalog() throws Exception {
        when(permissionService.getAllPermissions(server)).thenReturn(catalog());

        MvcResult result = v1MockMvc.perform(get(RESTMappingV1.MINECRAFT_ROLES)
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode sent = ApplicationJson.MAPPER.readTree(result.getResponse().getContentAsByteArray()).get("permissionCatalog");
        assertEquals(4, sent.size());
        assertEquals(PermissionService.PUNISHMENT_MODIFY_PARDON, sent.get(1).get("id").asString());
        assertEquals("Pardon Punishments", sent.get(1).get("name").asString());
        assertEquals("punishment", sent.get(1).get("category").asString());
        assertEquals(PermissionService.PUNISHMENT_MODIFY, sent.get(1).get("parentId").asString());
        assertFalse(sent.get(2).hasNonNull("parentId"));
        assertFalse(sent.get(1).get("superAdminOnly").asBoolean());
        assertTrue(sent.get(3).get("superAdminOnly").asBoolean());
    }

    private static List<Permission> catalog() {
        return List.of(
            new Permission(PermissionService.PUNISHMENT_MODIFY, "Modify Punishments", "All", "punishment"),
            new Permission(PermissionService.PUNISHMENT_MODIFY_PARDON, "Pardon Punishments", "Pardon", "punishment",
                PermissionService.PUNISHMENT_MODIFY),
            new Permission(PermissionService.TICKET_REPLY_ALL_NOTES, "Add Staff Notes", "Notes", "ticket"),
            new Permission(PermissionService.ADMIN_AUDIT_ROLLBACK, "Rollback Audit Actions", "Rollback", "admin", null, true));
    }

    @Test
    void v3RoleDetailReturnsBinaryResponseMappedFromRoleService() throws Exception {
        when(roleService.getRoleById(server, "admin")).thenReturn(Optional.of(new RoleResponse(
            "admin",
            "Admin",
            "Full access",
            List.of("first", "second"),
            true,
            1,
            3,
            Instant.ofEpochMilli(1_700_000_000_000L),
            Instant.ofEpochMilli(1_700_100_000_000L)
        )));

        MvcResult result = v3MockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        MinecraftRoleDetailResponse response = MinecraftRoleDetailResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(200, response.getStatus());
        assertEquals("admin", response.getRole().getId());
        assertEquals("Admin", response.getRole().getName());
        assertEquals("Full access", response.getRole().getDescription());
        assertEquals(List.of("first", "second"), response.getRole().getPermissionsList());
        assertTrue(response.getRole().getIsDefault());
        assertEquals(1, response.getRole().getOrder());
        assertEquals(1_700_000_000L, response.getRole().getCreatedAt().getSeconds());
        assertEquals(1_700_100_000L, response.getRole().getUpdatedAt().getSeconds());
        verify(roleService).getRoleById(same(server), eq("admin"));
    }

    @Test
    void v3RoleDetailNotFoundReturnsBinaryApiError() throws Exception {
        when(roleService.getRoleById(server, "missing")).thenReturn(Optional.empty());

        MvcResult result = v3MockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/roles/missing")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(404, error.getStatusCode());
        assertEquals("NOT_FOUND", error.getCode());
        assertEquals("Role not found", error.getMessage());
    }

    @Test
    void v3UpdateRolePermissionsCallsServiceAndReturnsBinarySuccess() throws Exception {
        RolePermissionChange change = RolePermissionChange.of(List.of("first", "second"), List.of("third"));
        when(roleService.changeRolePermissions(eq(server), eq("admin"), eq(change), any())).thenReturn(true);
        UpdateRolePermissionsRequest request = UpdateRolePermissionsRequest.newBuilder()
            .setIssuerId(ISSUER)
            .addAllGrant(List.of("first", "second"))
            .addRevoke("third")
            .build();

        MvcResult result = v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin/permissions")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        MinecraftRoleMutationResponse response = MinecraftRoleMutationResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(200, response.getStatus());
        assertTrue(response.getSuccess());
        assertEquals("", response.getMessage());
        verify(roleService).changeRolePermissions(same(server), eq("admin"), eq(change), any());
    }

    @Test
    void v3UpdateRolePermissionsMissingRoleReturnsBinaryApiError() throws Exception {
        RolePermissionChange change = RolePermissionChange.of(List.of("first"), List.of());
        when(roleService.changeRolePermissions(eq(server), eq("missing"), eq(change), any())).thenReturn(false);
        UpdateRolePermissionsRequest request = UpdateRolePermissionsRequest.newBuilder()
            .setIssuerId(ISSUER)
            .addGrant("first")
            .build();

        MvcResult result = v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/missing/permissions")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(404, error.getStatusCode());
        assertEquals("NOT_FOUND", error.getCode());
        assertEquals("Role not found", error.getMessage());
        verify(roleService).changeRolePermissions(same(server), eq("missing"), eq(change), any());
    }

    @Test
    void v3UpdateRolePermissionsEmptyChangeCallsServiceAndReturnsBinarySuccess() throws Exception {
        RolePermissionChange change = RolePermissionChange.of(List.of(), List.of());
        when(roleService.changeRolePermissions(eq(server), eq("admin"), eq(change), any())).thenReturn(true);
        UpdateRolePermissionsRequest request = UpdateRolePermissionsRequest.newBuilder().setIssuerId(ISSUER).build();

        MvcResult result = v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin/permissions")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        MinecraftRoleMutationResponse response = MinecraftRoleMutationResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(200, response.getStatus());
        assertTrue(response.getSuccess());
        assertEquals("", response.getMessage());
        verify(roleService).changeRolePermissions(same(server), eq("admin"), eq(change), any());
    }

    @Test
    void v3UpdateRolePermissionsRefusesGrantingAndRevokingTheSamePermission() throws Exception {
        UpdateRolePermissionsRequest request = UpdateRolePermissionsRequest.newBuilder()
            .setIssuerId(ISSUER)
            .addGrant("first")
            .addRevoke("first")
            .build();

        MvcResult result = v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin/permissions")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        assertEquals("INVALID_ARGUMENT", ApiError.parseFrom(result.getResponse().getContentAsByteArray()).getCode());
        verify(roleService, never()).changeRolePermissions(any(), any(), any(), any());
    }

    @Test
    void v3UpdateRolePermissionsRejectsWhitespacePermissionWithBinaryApiError() throws Exception {
        UpdateRolePermissionsRequest request = UpdateRolePermissionsRequest.newBuilder()
            .setIssuerId(ISSUER)
            .addRevoke("   ")
            .build();

        MvcResult result = v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin/permissions")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(400, error.getStatusCode());
        assertEquals("INVALID_ARGUMENT", error.getCode());
        assertTrue(error.getFieldViolationsList().stream()
            .anyMatch(violation -> violation.getField().contains("revoke")));
    }

    @Test
    void v3UpdateRolePermissionsRejectsOversizedPermissionWithBinaryApiError() throws Exception {
        UpdateRolePermissionsRequest request = UpdateRolePermissionsRequest.newBuilder()
            .setIssuerId(ISSUER)
            .addGrant("a".repeat(129))
            .build();

        MvcResult result = v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin/permissions")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(400, error.getStatusCode());
        assertEquals("INVALID_ARGUMENT", error.getCode());
        assertTrue(error.getFieldViolationsList().stream()
            .anyMatch(violation -> violation.getField().contains("grant")));
    }

    @Test
    void v3UpdateRolePermissionsResolvesThePerformerFromTheIssuerInTheBody() throws Exception {
        when(roleService.changeRolePermissions(eq(server), eq("admin"), any(), any())).thenReturn(true);

        v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin/permissions")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(UpdateRolePermissionsRequest.newBuilder().addGrant("first").setIssuerId(ISSUER).build().toByteArray()))
            .andExpect(status().isOk());

        verify(roleAuthorization).minecraftIssuerPerformer(same(server), argThat(issuer -> ISSUER.equals(issuer.staffId())));
    }

    @Test
    void v3UpdateRolePermissionsPassesTheConsoleMarkerToTheAuthorization() throws Exception {
        when(roleService.changeRolePermissions(eq(server), eq("admin"), any(), any())).thenReturn(true);

        v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin/permissions")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(UpdateRolePermissionsRequest.newBuilder().addGrant("first").setConsole(true).build().toByteArray()))
            .andExpect(status().isOk());

        verify(roleAuthorization).minecraftIssuerPerformer(same(server), argThat(MinecraftIssuer::isConsole));
    }

    @Test
    void v3UpdateRolePermissionsWithoutExactlyOneIssuerIsRefused() throws Exception {
        for (UpdateRolePermissionsRequest request : List.of(
            UpdateRolePermissionsRequest.newBuilder().addGrant("first").build(),
            UpdateRolePermissionsRequest.newBuilder().addGrant("first").setIssuerId(ISSUER).setConsole(true).build())) {
            MvcResult result = v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin/permissions")
                    .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                    .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                    .content(request.toByteArray()))
                .andExpect(status().isBadRequest())
                .andReturn();

            assertEquals(MinecraftIssuer.ISSUER_REQUIRED, ApiError.parseFrom(result.getResponse().getContentAsByteArray()).getCode());
        }
        verify(roleService, never()).changeRolePermissions(any(), any(), any(), any());
    }

    @Test
    void v1UpdateRolePermissionsWithoutAnIssuerIsRefused() throws Exception {
        MvcResult result = v1MockMvc.perform(patch(RESTMappingV1.MINECRAFT_ROLES + "/admin/permissions")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content("""
                    {"permissions":["first"]}
                    """))
            .andExpect(status().isBadRequest())
            .andReturn();

        JsonNode json = ApplicationJson.MAPPER.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(MinecraftIssuer.ISSUER_REQUIRED, json.get("code").asString());
        verify(roleService, never()).updateRolePermissions(any(), any(), any(), any());
    }

    @Test
    void v3UpdateRolePermissionsRejectsJsonContentTypeWithBinaryApiError() throws Exception {
        MvcResult result = v3MockMvc.perform(put(RESTMappingV3.PREFIX_MINECRAFT + "/roles/admin/permissions")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content("{\"permissions\":[\"first\"]}"))
            .andExpect(status().isUnsupportedMediaType())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(415, error.getStatusCode());
        assertEquals("UNSUPPORTED_MEDIA_TYPE", error.getCode());
    }

    @Test
    void v3RoleListRejectsJsonAcceptWithBinaryApiError() throws Exception {
        MvcResult result = v3MockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/roles")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isNotAcceptable())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(406, error.getStatusCode());
        assertEquals("NOT_ACCEPTABLE", error.getCode());
    }

    @Test
    void v1RoleListStillReturnsJsonEnvelope() throws Exception {
        when(roleService.getAllRoles(server)).thenReturn(List.of(new RoleResponse(
            "admin",
            "Admin",
            "Full access",
            List.of("modl.roles.view"),
            true,
            1,
            3,
            Instant.ofEpochMilli(1_700_000_000_000L),
            Instant.ofEpochMilli(1_700_100_000_000L)
        )));

        MvcResult result = v1MockMvc.perform(get(RESTMappingV1.MINECRAFT_ROLES)
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        JsonNode json = ApplicationJson.MAPPER.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(200, json.get("status").asInt());
        assertEquals("admin", json.get("roles").get(0).get("id").asString());
        assertFalse(result.getResponse().getContentType().contains(ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE));
    }

    @Test
    void v1RoleDetailStillReturnsJsonEnvelope() throws Exception {
        when(roleService.getRoleById(server, "admin")).thenReturn(Optional.of(new RoleResponse(
            "admin",
            "Admin",
            "Full access",
            List.of("modl.roles.view"),
            true,
            1,
            3,
            Instant.ofEpochMilli(1_700_000_000_000L),
            Instant.ofEpochMilli(1_700_100_000_000L)
        )));

        MvcResult result = v1MockMvc.perform(get(RESTMappingV1.MINECRAFT_ROLES + "/admin")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        JsonNode json = ApplicationJson.MAPPER.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(200, json.get("status").asInt());
        assertEquals("admin", json.get("role").get("id").asString());
        assertFalse(result.getResponse().getContentType().contains(ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE));
    }

    @Test
    void v1UpdateRolePermissionsStillReturnsJsonEnvelope() throws Exception {
        when(roleService.updateRolePermissions(eq(server), eq("admin"), eq(List.of("first")), any())).thenReturn(true);

        MvcResult result = v1MockMvc.perform(patch(RESTMappingV1.MINECRAFT_ROLES + "/admin/permissions")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content("""
                    {"permissions":["first"],"issuerId":"staff-admin"}
                    """))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        JsonNode json = ApplicationJson.MAPPER.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(200, json.get("status").asInt());
        assertTrue(json.get("success").asBoolean());
        assertFalse(result.getResponse().getContentType().contains(ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE));
        verify(roleService).updateRolePermissions(eq(server), eq("admin"), eq(List.of("first")), any());
    }
}
