package gg.modl.backend.api.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.StaffInvitations;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class MinecraftStaffApiTest {

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void listStaff() throws Exception {
        var response = api.minecraftGet("/v1/minecraft/staff");
        JsonHelper.assertStatus(response, 200);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("staff"));
    }

    @Test
    void getPermissions() throws Exception {
        var response = api.minecraftGet("/v1/minecraft/staff/permissions");
        JsonHelper.assertStatus(response, 200);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("data"));
    }

    @Test
    void updateStaffRole() throws Exception {
        // Get a staff member to update
        var listResponse = api.minecraftGet("/v1/minecraft/staff");
        var json = JsonHelper.parseObject(listResponse.body());
        var staff = json.getAsJsonArray("staff");
        assertFalse(staff.isEmpty(), "The fixture must provide staff");

        String staffId = staff.get(0).getAsJsonObject().get("id").getAsString();
        String currentRole = staff.get(0).getAsJsonObject().get("role").getAsString();
        String path = "/v1/minecraft/staff/" + staffId + "/role";

        var missingIssuer = api.minecraftPatch(path, Map.of("role", currentRole));
        JsonHelper.assertStatus(missingIssuer, 400);
        assertEquals("MINECRAFT_ISSUER_REQUIRED", JsonHelper.parseObject(missingIssuer.body()).get("code").getAsString());
        JsonHelper.assertStatus(api.minecraftPatch(path, Map.of("role", currentRole, "console", true)), 403);
        JsonHelper.assertStatus(api.minecraftPatch(path, Map.of("role", currentRole, "issuerId", "unknown-staff")), 403);
        String actingAdmin = StaffInvitations.inviteAndAccept(api, "acting-admin@example.com", "Admin");
        JsonHelper.assertStatus(api.minecraftPatch(path, Map.of("role", currentRole, "issuerId", actingAdmin)), 200);
    }
}
