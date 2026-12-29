package gg.modl.backend.api.panel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.ControllerRoutes;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.JsonLists;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelRoleApiTest {
    private static final String ROLES = "/v1/panel/roles";
    private static final String SUPER_ADMIN_ROLE_ID = "super-admin";

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void listRoles() throws Exception {
        assertThat(JsonLists.texts(roles(), "id")).contains(SUPER_ADMIN_ROLE_ID, "admin", "moderator", "helper");
    }

    @Test
    void getPermissions() throws Exception {
        var response = api.panelGet(ROLES + "/permissions");

        assertThat(JsonLists.texts(JsonLists.listed(response, "permissions"), "id")).contains("admin.staff.manage", "ticket.view.all");
    }

    @Test
    void aSingleRoleHasNoRouteOfItsOwn() throws Exception {
        assertThat(ControllerRoutes.linesUnder(ROLES)).contains("GET " + ROLES).doesNotContain("GET " + ROLES + "/{id}");
    }

    @Test
    void createAndDeleteRole() throws Exception {
        String roleId = create("API Test Role");
        try {
            JsonObject role = role(roleId);
            assertEquals("API Test Role", role.get("name").getAsString());
            assertEquals("Created by automated API test", role.get("description").getAsString());
        } finally {
            JsonHelper.assertStatus(api.panelDelete(ROLES + "/" + roleId), 200);
        }
        assertThat(JsonLists.texts(roles(), "id")).doesNotContain(roleId);
    }

    @Test
    void updateRole() throws Exception {
        String roleId = create("API Test Update");
        try {
            JsonHelper.assertStatus(api.panelPut(ROLES + "/" + roleId, Map.of(
                "name", "API Test Updated",
                "description", "Updated by test",
                "permissions", List.of("ticket.view.all"))), 200);

            JsonObject role = role(roleId);
            assertEquals("API Test Updated", role.get("name").getAsString());
            assertEquals("Updated by test", role.get("description").getAsString());
            assertThat(role.getAsJsonArray("permissions")).containsExactly(new JsonPrimitive("ticket.view.all"));
        } finally {
            JsonHelper.assertStatus(api.panelDelete(ROLES + "/" + roleId), 200);
        }
    }

    @Test
    void aRoleSomeoneElseChangedMeanwhileIsNotOverwritten() throws Exception {
        String roleId = create("API Test Conflict");
        try {
            long loadedAt = role(roleId).get("updatedAt").getAsLong();
            Map<String, Object> change = Map.of("name", "API Test Conflict", "description", "First",
                "permissions", List.of(), "expectedUpdatedAt", loadedAt);
            JsonHelper.assertStatus(api.panelPut(ROLES + "/" + roleId, change), 200);

            var second = api.panelPut(ROLES + "/" + roleId, Map.of("name", "API Test Conflict", "description", "Second",
                "permissions", List.of(), "expectedUpdatedAt", loadedAt));

            JsonHelper.assertStatus(second, 409);
            assertEquals("ROLE_CHANGED", JsonHelper.parseObject(second.body()).get("code").getAsString());
            assertEquals("First", role(roleId).get("description").getAsString());
        } finally {
            JsonHelper.assertStatus(api.panelDelete(ROLES + "/" + roleId), 200);
        }
    }

    @Test
    void rolesKeepTheOrderTheyAreGiven() throws Exception {
        List<String> original = rankableRoles();
        assertThat(original).hasSizeGreaterThan(1);
        try {
            JsonHelper.assertStatus(reorder(original.reversed()), 200);

            assertEquals(original.reversed(), rankableRoles());
        } finally {
            JsonHelper.assertStatus(reorder(original), 200);
        }
        assertEquals(original, rankableRoles());
    }

    private static HttpResponse<String> reorder(List<String> ids) throws Exception {
        List<Map<String, Object>> order = IntStream.range(0, ids.size())
            .mapToObj(index -> Map.<String, Object>of("id", ids.get(index), "order", index + 1))
            .toList();
        return api.panelPost(ROLES + "/reorder", Map.of("roleOrder", order));
    }

    private static List<String> rankableRoles() throws Exception {
        return JsonLists.texts(roles(), "id").stream().filter(id -> !SUPER_ADMIN_ROLE_ID.equals(id)).toList();
    }

    private static String create(String name) throws Exception {
        var created = api.panelPost(ROLES, Map.of(
            "name", name,
            "description", "Created by automated API test",
            "permissions", List.of()));
        JsonHelper.assertStatus(created, 201);
        return JsonHelper.parseObject(created.body()).getAsJsonObject("role").get("id").getAsString();
    }

    private static List<JsonObject> roles() throws Exception {
        return JsonLists.listed(api.panelGet(ROLES), "roles");
    }

    private static JsonObject role(String id) throws Exception {
        return JsonLists.named(roles(), "id", id);
    }

    @Test
    void reorderingTheSuperAdminRoleOrToOrderZeroIsRefused() throws Exception {
        JsonHelper.assertStatus(api.panelPost(ROLES + "/reorder",
            Map.of("roleOrder", List.of(Map.of("id", SUPER_ADMIN_ROLE_ID, "order", 5)))), 403);
        JsonHelper.assertStatus(api.panelPost(ROLES + "/reorder",
            Map.of("roleOrder", List.of(Map.of("id", "helper", "order", 0)))), 400);
    }

    @Test
    void aRoleWithAPermissionNobodyCanGrantOrAnUnknownPermissionIsRefused() throws Exception {
        var superAdminOnly = api.panelPost(ROLES, Map.of(
            "name", "Rollback Try " + System.currentTimeMillis(),
            "description", "",
            "permissions", List.of("admin.audit.rollback")
        ));
        JsonHelper.assertStatus(superAdminOnly, 403);
        assertEquals("PERMISSION_DENIED", JsonHelper.parseObject(superAdminOnly.body()).get("code").getAsString());

        var unknown = api.panelPost(ROLES, Map.of(
            "name", "Unknown Try " + System.currentTimeMillis(),
            "description", "",
            "permissions", List.of("ticket.reply.al")
        ));
        JsonHelper.assertStatus(unknown, 400);
        assertEquals("INVALID_ARGUMENT", JsonHelper.parseObject(unknown.body()).get("code").getAsString());
    }

    @Test
    void aMissingRoleAnswersNotFoundWithAMachineCode() throws Exception {
        String path = ROLES + "/custom-missing-role";
        Map<String, Object> body = Map.of("name", "Missing " + System.currentTimeMillis(), "permissions", List.of());

        for (var response : List.of(api.panelPut(path, body), api.panelDelete(path))) {
            JsonHelper.assertStatus(response, 404);
            assertEquals("NOT_FOUND", JsonHelper.parseObject(response.body()).get("code").getAsString());
        }
    }
}
