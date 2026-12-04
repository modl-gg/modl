package gg.modl.backend.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.StaffInvitations;
import gg.modl.backend.support.TestDatabase;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelStaffApiTest {

    private static final String FIXTURE_STAFF = "helper";
    private static final Set<Integer> REMOVED_ROUTE_STATUSES = Set.of(403, 404, 405);

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void listStaff() throws Exception {
        var response = api.panelGet("/v1/panel/staff");
        JsonHelper.assertStatus(response, 200);
        var arr = JsonHelper.parseArrayField(response.body(), "staff");
        assertNotNull(arr);
    }

    @Test
    void invitedStaffJoinAndCanBeRemoved() throws Exception {
        long suffix = System.currentTimeMillis();
        String testEmail = "api-test-" + suffix + "@example.com";
        String testUsername = "api_test_" + suffix;

        String staffId = StaffInvitations.inviteAndAccept(api, testEmail, "Moderator");

        if (TestDatabase.isAvailable()) {
            assertNotNull(TestDatabase.getInstance().findStaffByUsername(testUsername), "Staff should exist in DB after joining");
        }

        JsonHelper.assertStatus(api.panelDelete("/v1/panel/staff/" + staffId), 200);

        if (TestDatabase.isAvailable()) {
            assertNull(TestDatabase.getInstance().findStaffByUsername(testUsername), "Staff should not exist in DB after deletion");
        }
    }

    @Test
    void removedStaffRoutesAreGone() throws Exception {
        String username = persistedStaffUsername();

        assertRefused(api.panelPost("/v1/panel/staff", Map.of("email", "direct@example.com", "username", "direct")));
        assertRefused(api.panelPatch("/v1/panel/staff/" + username, Map.of("username", username)));
        assertRefused(api.panelGet("/v1/panel/staff/check-username/" + username));
        assertRefused(api.panelGet("/v1/panel/staff/available-players"));
    }

    private static void assertRefused(HttpResponse<String> response) {
        assertTrue(REMOVED_ROUTE_STATUSES.contains(response.statusCode()),
            () -> response.uri() + " answered " + response.statusCode());
    }

    @Test
    void updateStaffRole() throws Exception {
        var listResponse = api.panelGet("/v1/panel/staff");
        var arr = JsonHelper.parseArrayField(listResponse.body(), "staff");
        assertTrue(arr.size() >= 2, "The fixture must provide at least 2 entries");

        var staff = StreamSupport.stream(arr.spliterator(), false)
            .map(JsonElement::getAsJsonObject)
            .filter(member -> FIXTURE_STAFF.equals(stringField(member, "username")))
            .findFirst()
            .orElseThrow(() -> new AssertionError("The fixture must provide " + FIXTURE_STAFF));
        String staffId = staff.get("id").getAsString();
        String currentRole = staff.has("role") ? staff.get("role").getAsString() : "Moderator";

        // Set same role (idempotent)
        var response = api.panelPatch("/v1/panel/staff/" + staffId + "/role", Map.of(
            "role", currentRole
        ));
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void inviteStaff() throws Exception {
        var response = api.panelPost("/v1/panel/staff/invite", Map.of(
            "email", "invite-test-" + System.currentTimeMillis() + "@example.com",
            "role", "Moderator"
        ));
        int inviteStatus = response.statusCode();
        assertTrue(inviteStatus == 200 || inviteStatus == 201, "Expected 200 or 201 but got " + inviteStatus);
    }

    @Test
    void inviteWithoutAValidAddressAnswersTheCodedErrorBody() throws Exception {
        var response = api.panelPost("/v1/panel/staff/invite", Map.of("email", "not-an-email", "role", "Moderator"));

        JsonHelper.assertStatus(response, 400);
        JsonObject body = JsonHelper.parseObject(response.body());
        assertEquals(400, body.get("status").getAsInt());
        assertEquals("STAFF_INVITE_EMAIL_INVALID", body.get("code").getAsString());
        assertEquals("A valid email address is required.", body.get("message").getAsString());
        assertEquals("A valid email address is required.", body.get("error").getAsString());
        assertFalse(body.has("failed"));
    }

    @Test
    void assignMinecraftPlayer() throws Exception {
        var listResponse = api.panelGet("/v1/panel/staff");
        var arr = JsonHelper.parseArrayField(listResponse.body(), "staff");
        assertFalse(arr.isEmpty(), "The fixture must provide arr");
        String email = arr.get(0).getAsJsonObject().get("email").getAsString();

        var response = api.panelPatch("/v1/panel/staff/" + email + "/minecraft-player", Map.of());
        JsonHelper.assertStatus(response, 200);
    }

    private static String persistedStaffUsername() throws Exception {
        var staff = JsonHelper.parseArrayField(api.panelGet("/v1/panel/staff").body(), "staff");
        Optional<String> username = StreamSupport.stream(staff.spliterator(), false)
            .map(JsonElement::getAsJsonObject)
            .filter(member -> !stringField(member, "id").isEmpty())
            .map(member -> stringField(member, "username"))
            .filter(name -> !name.isEmpty())
            .findFirst();
        assertTrue(username.isPresent(), "The fixture must provide a persisted staff member with a username");
        return username.get();
    }

    private static String stringField(JsonObject object, String field) {
        return object.has(field) ? object.get(field).getAsString() : "";
    }
}
