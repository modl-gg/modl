package gg.modl.backend.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.TestDatabase;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelRoleApiTest {
    private static final String SUPER_ADMIN_ROLE_ID = "super-admin";

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void listRoles() throws Exception {
        var response = api.panelGet("/v1/panel/roles");
        JsonHelper.assertStatus(response, 200);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("roles"));
    }

    @Test
    void getPermissions() throws Exception {
        var response = api.panelGet("/v1/panel/roles/permissions");
        JsonHelper.assertStatus(response, 200);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("permissions") || json.has("categories"));
    }

    @Test
    void getRoleById() throws Exception {
        var listResponse = api.panelGet("/v1/panel/roles");
        var roles = JsonHelper.parseObject(listResponse.body()).getAsJsonArray("roles");
        assertFalse(roles.isEmpty(), "The fixture must provide roles");

        String roleId = roles.get(0).getAsJsonObject().get("id").getAsString();
        var response = api.panelGet("/v1/panel/roles/" + roleId);
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void createAndDeleteRole() throws Exception {
        String roleName = "API Test Role " + System.currentTimeMillis();
        var createResponse = api.panelPost("/v1/panel/roles", Map.of(
            "name", roleName,
            "description", "Created by automated API test",
            "permissions", List.of()
        ));
        int status = createResponse.statusCode();
        assertTrue(status == 200 || status == 201, "Expected 200 or 201 but got " + status);

        var json = JsonHelper.parseObject(createResponse.body());
        String roleId = null;
        if (json.has("role")) {
            roleId = json.getAsJsonObject("role").get("id").getAsString();
        } else if (json.has("id")) {
            roleId = json.get("id").getAsString();
        }

        assertNotNull(roleId, "The response must carry the created id");
        // DB VERIFICATION: confirm role created
        if (TestDatabase.isAvailable() && roleId != null) {
            var dbRole = TestDatabase.getInstance().findRoleById(roleId);
            assertNotNull(dbRole, "Role should exist in DB after creation");
        }

        if (roleId != null) {
            // Cleanup: delete
            var deleteResponse = api.panelDelete("/v1/panel/roles/" + roleId);
            JsonHelper.assertStatus(deleteResponse, 200);

            // DB VERIFICATION: confirm role deleted
            if (TestDatabase.isAvailable()) {
                var dbRole = TestDatabase.getInstance().findRoleById(roleId);
                assertNull(dbRole, "Role should not exist in DB after deletion");
            }
        }
    }

    @Test
    void updateRole() throws Exception {
        // Create a role to update
        var createResponse = api.panelPost("/v1/panel/roles", Map.of(
            "name", "API Test Update " + System.currentTimeMillis(),
            "description", "Will be updated",
            "permissions", List.of()
        ));
        JsonHelper.assertSuccess(createResponse);

        var json = JsonHelper.parseObject(createResponse.body());
        String roleId = json.has("role") ?
                        json.getAsJsonObject("role").get("id").getAsString() :
                        json.has("id") ? json.get("id").getAsString() : null;
        assertNotNull(roleId);

        var updateResponse = api.panelPut("/v1/panel/roles/" + roleId, Map.of(
            "name", "API Test Updated " + System.currentTimeMillis(),
            "description", "Updated by test",
            "permissions", List.of()
        ));
        JsonHelper.assertStatus(updateResponse, 200);

        // Cleanup
        api.panelDelete("/v1/panel/roles/" + roleId);
    }

    @Test
    void reorderRoles() throws Exception {
        var listResponse = api.panelGet("/v1/panel/roles");
        var roles = JsonHelper.parseObject(listResponse.body()).getAsJsonArray("roles");
        assertTrue(roles.size() >= 2, "The fixture must provide at least 2 entries");

        List<Map<String, Object>> roleOrder = new ArrayList<>();
        for (int i = 0; i < roles.size(); i++) {
            String id = roles.get(i).getAsJsonObject().get("id").getAsString();
            if (!SUPER_ADMIN_ROLE_ID.equals(id)) {
                roleOrder.add(Map.of("id", id, "order", roleOrder.size() + 1));
            }
        }

        var response = api.panelPost("/v1/panel/roles/reorder", Map.of("roleOrder", roleOrder));
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void reorderingTheSuperAdminRoleOrToOrderZeroIsRefused() throws Exception {
        JsonHelper.assertStatus(api.panelPost("/v1/panel/roles/reorder",
            Map.of("roleOrder", List.of(Map.of("id", SUPER_ADMIN_ROLE_ID, "order", 5)))), 403);
        JsonHelper.assertStatus(api.panelPost("/v1/panel/roles/reorder",
            Map.of("roleOrder", List.of(Map.of("id", "helper", "order", 0)))), 400);
    }

    @Test
    void aRoleWithAPermissionNobodyCanGrantOrAnUnknownPermissionIsRefused() throws Exception {
        var superAdminOnly = api.panelPost("/v1/panel/roles", Map.of(
            "name", "Rollback Try " + System.currentTimeMillis(),
            "description", "",
            "permissions", List.of("admin.audit.rollback")
        ));
        JsonHelper.assertStatus(superAdminOnly, 403);
        assertEquals("PERMISSION_DENIED", JsonHelper.parseObject(superAdminOnly.body()).get("code").getAsString());

        var unknown = api.panelPost("/v1/panel/roles", Map.of(
            "name", "Unknown Try " + System.currentTimeMillis(),
            "description", "",
            "permissions", List.of("ticket.reply.al")
        ));
        JsonHelper.assertStatus(unknown, 400);
        assertEquals("INVALID_ARGUMENT", JsonHelper.parseObject(unknown.body()).get("code").getAsString());
    }

    @Test
    void aMissingRoleAnswersNotFoundWithAMachineCode() throws Exception {
        String path = "/v1/panel/roles/custom-missing-role";
        Map<String, Object> body = Map.of("name", "Missing " + System.currentTimeMillis(), "permissions", List.of());

        for (var response : List.of(api.panelGet(path), api.panelPut(path, body), api.panelDelete(path))) {
            JsonHelper.assertStatus(response, 404);
            assertEquals("NOT_FOUND", JsonHelper.parseObject(response.body()).get("code").getAsString());
        }
    }
}

