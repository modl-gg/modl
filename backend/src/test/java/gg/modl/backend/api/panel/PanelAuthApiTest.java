package gg.modl.backend.api.panel;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.StaffSessions;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelAuthApiTest {

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void sendEmailCode() throws Exception {
        var response = api.publicPost("/v1/panel/auth/send-email-code", Map.of("email", "nobody@example.com"));

        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "success");
    }

    @Test
    void verifyEmailCode() throws Exception {
        var session = StaffSessions.joinAndSignIn(api, "code-login@example.com", "Helper");

        JsonHelper.assertStatus(session.panelGet("/v1/panel/auth/me"), 200);
    }

    @Test
    void logout() throws Exception {
        var session = StaffSessions.joinAndSignIn(api, "code-logout@example.com", "Helper");

        JsonHelper.assertStatus(session.panelPost("/v1/panel/auth/logout", Map.of()), 200);
        JsonHelper.assertStatus(session.panelGet("/v1/panel/auth/me"), 401);
    }

    @Test
    void getMe() throws Exception {
        var response = api.panelGet("/v1/panel/auth/me");
        JsonHelper.assertStatus(response, 200);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("id") || json.has("email"));
    }

    @Test
    void getPermissions() throws Exception {
        var response = api.panelGet("/v1/panel/auth/permissions");
        JsonHelper.assertStatus(response, 200);
        var arr = JsonHelper.parseArrayField(response.body(), "permissions");
        assertNotNull(arr);
    }

    @Test
    void updateProfile() throws Exception {
        // Get current profile first
        var meResponse = api.panelGet("/v1/panel/auth/me");
        var me = JsonHelper.parseObject(meResponse.body());
        String currentUsername = me.has("username") ? me.get("username").getAsString() : "test";

        // Update with same values (idempotent)
        var response = api.panelPatch("/v1/panel/auth/profile", Map.of(
            "username", currentUsername
        ));
        JsonHelper.assertStatus(response, 200);
    }
}
