package gg.modl.backend.api.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class MinecraftRoleApiTest {

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void listRoles() throws Exception {
        var response = api.minecraftGet("/v1/minecraft/roles");
        JsonHelper.assertStatus(response, 200);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("roles"));
    }

    @Test
    void getRoleById() throws Exception {
        var listResponse = api.minecraftGet("/v1/minecraft/roles");
        var roles = JsonHelper.parseObject(listResponse.body()).getAsJsonArray("roles");
        assertFalse(roles.isEmpty(), "The fixture must provide roles");

        String roleId = roles.get(0).getAsJsonObject().get("id").getAsString();
        var response = api.minecraftGet("/v1/minecraft/roles/" + roleId);
        JsonHelper.assertStatus(response, 200);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("role"));
    }

    @Test
    void updateRolePermissionsNeedsAStaffIssuer() throws Exception {
        var listResponse = api.minecraftGet("/v1/minecraft/roles");
        var roles = JsonHelper.parseObject(listResponse.body()).getAsJsonArray("roles");
        assertFalse(roles.isEmpty(), "The fixture must provide roles");

        JsonObject role = null;
        for (int i = roles.size() - 1; i >= 0; i--) {
            var candidate = roles.get(i).getAsJsonObject();
            String candidateId = candidate.get("id").getAsString();
            if (candidateId != null && !candidateId.contains("super-admin")) {
                role = candidate;
                break;
            }
        }
        assertNotNull(role);

        String roleId = role.get("id").getAsString();
        var permissions = role.getAsJsonArray("permissions");

        List<String> permList = new ArrayList<>();
        permissions.forEach(p -> permList.add(p.getAsString()));

        String path = "/v1/minecraft/roles/" + roleId + "/permissions";
        var missingIssuer = api.minecraftPatch(path, Map.of("permissions", permList));
        JsonHelper.assertStatus(missingIssuer, 400);
        assertEquals("MINECRAFT_ISSUER_REQUIRED", JsonHelper.parseObject(missingIssuer.body()).get("code").getAsString());
        JsonHelper.assertStatus(api.minecraftPatch(path, Map.of("permissions", permList, "console", true)), 403);
        JsonHelper.assertStatus(api.minecraftPatch(path, Map.of("permissions", permList, "issuerId", "unknown-staff")), 403);
    }

    @Test
    void anUnknownRoleAnswersNotFoundWithAMachineCode() throws Exception {
        var response = api.minecraftGet("/v1/minecraft/roles/custom-missing-role");
        JsonHelper.assertStatus(response, 404);
        assertEquals("NOT_FOUND", JsonHelper.parseObject(response.body()).get("code").getAsString());
    }
}
