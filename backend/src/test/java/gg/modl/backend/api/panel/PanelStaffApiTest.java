package gg.modl.backend.api.panel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.ControllerRoutes;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.JsonLists;
import gg.modl.backend.support.StaffInvitations;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelStaffApiTest {

    private static final String FIXTURE_STAFF = "helper";

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void listStaff() throws Exception {
        var response = api.panelGet("/v1/panel/staff");

        assertThat(JsonLists.texts(JsonLists.listed(response, "staff"), "username")).contains(FIXTURE_STAFF);
        JsonObject body = JsonHelper.parseObject(response.body());
        assertThat(JsonLists.texts(JsonLists.objects(body, "grantableRoles"), "id"))
            .contains("admin", "moderator", "helper").doesNotContain("super-admin");
    }

    @Test
    void theListNamesTheActionsTheOwnerMayTakeOnAMember() throws Exception {
        JsonObject helper = JsonLists.named(staff(), "username", FIXTURE_STAFF);

        assertThat(helper.getAsJsonArray("allowedActions"))
            .contains(new JsonPrimitive("STAFF_MEMBER_ACTION_CHANGE_ROLE"), new JsonPrimitive("STAFF_MEMBER_ACTION_REMOVE"));
    }

    @Test
    void invitedStaffJoinAndCanBeRemoved() throws Exception {
        long suffix = System.currentTimeMillis();
        String testEmail = "api-test-" + suffix + "@example.com";

        String staffId = StaffInvitations.inviteAndAccept(api, testEmail, "Moderator");

        assertEquals("api_test_" + suffix, member(staffId).get("username").getAsString());

        JsonHelper.assertStatus(api.panelDelete("/v1/panel/staff/" + staffId), 200);

        assertThat(JsonLists.texts(staff(), "id")).isNotEmpty().doesNotContain(staffId);
    }

    @Test
    void removedStaffRoutesHaveNoHandler() throws Exception {
        assertThat(ControllerRoutes.linesUnder("/v1/panel/staff"))
            .contains("GET /v1/panel/staff")
            .doesNotContain("POST /v1/panel/staff", "PATCH /v1/panel/staff/{username}",
                "GET /v1/panel/staff/check-username/{username}", "GET /v1/panel/staff/available-players");
    }

    @Test
    void aRoleChangeIsStored() throws Exception {
        String staffId = StaffInvitations.inviteAndAccept(api, "role-change@example.com", "Helper");

        JsonHelper.assertStatus(api.panelPatch("/v1/panel/staff/" + staffId + "/role", Map.of("role", "Moderator")), 200);

        assertEquals("Moderator", member(staffId).get("role").getAsString());
        JsonHelper.assertStatus(api.panelDelete("/v1/panel/staff/" + staffId), 200);
    }

    @Test
    void anInvitationIsListedUntilItIsAccepted() throws Exception {
        String email = "invite-test@example.com";

        var response = api.panelPost("/v1/panel/staff/invite", Map.of("email", email, "role", "Moderator"));

        JsonHelper.assertStatus(response, 201);
        JsonObject invitation = JsonLists.named(staff(), "email", email);
        assertEquals("STAFF_MEMBER_KIND_INVITATION", invitation.get("kind").getAsString());
        assertEquals("Moderator", invitation.get("role").getAsString());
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
    void clearingTheMinecraftAccountOfAMemberWithoutOneChangesNothing() throws Exception {
        String email = JsonLists.named(staff(), "username", FIXTURE_STAFF).get("email").getAsString();

        JsonHelper.assertStatus(api.panelPatch("/v1/panel/staff/" + email + "/minecraft-player", Map.of()), 200);

        JsonObject helper = JsonLists.named(staff(), "username", FIXTURE_STAFF);
        assertTrue(!helper.has("assignedMinecraftUuid") || helper.get("assignedMinecraftUuid").getAsString().isEmpty());
    }

    private static List<JsonObject> staff() throws Exception {
        return JsonLists.listed(api.panelGet("/v1/panel/staff"), "staff");
    }

    private static JsonObject member(String staffId) throws Exception {
        return JsonLists.named(staff(), "id", staffId);
    }
}
