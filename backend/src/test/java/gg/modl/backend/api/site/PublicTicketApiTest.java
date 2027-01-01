package gg.modl.backend.api.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.TestDataProvider;
import gg.modl.backend.support.TestDatabase;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PublicTicketApiTest {

    private static final Map<String, String> BUG_ANSWERS = Map.of(
        "1753243804677", "The lever is stuck",
        "1753243846548", "1.21 on survival",
        "1753243865490", "Pull the lever");

    static ApiClient api;

    private static String testUuid;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();

        testUuid = TestDataProvider.getPlayers().get(0).uuid();
    }

    @Test
    void createAndGetTicket() throws Exception {
        var createResponse = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "subject", "Public API Test Ticket",
            "description", "Created by automated public API test",
            "creatorName", "PublicUser",
            "formData", BUG_ANSWERS
        ));
        JsonHelper.assertStatus(createResponse, 201);

        var json = JsonHelper.parseObject(createResponse.body());
        assertTrue(json.has("ticketId"));
        String ticketId = json.get("ticketId").getAsString();
        String accessKey = accessKey(json);

        var dbTicket = TestDatabase.getInstance().findTicketById(ticketId);
        assertNotNull(dbTicket, "Ticket should exist in DB after public creation");
        assertEquals("bug", dbTicket.getType());

        var bareIdResponse = api.publicGet("/v1/public/tickets/" + ticketId);
        JsonHelper.assertStatus(bareIdResponse, 403);
        JsonHelper.assertStatus(api.publicGet("/v1/public/tickets/" + ticketId + "?token=" + accessKey), 403);

        JsonHelper.assertStatus(api.panelPost("/v1/panel/tickets/" + ticketId + "/tags", Map.of("tag", "staff-only")), 200);

        var getResponse = api.recordGet("/v1/public/tickets/" + ticketId, accessKey);
        JsonHelper.assertStatus(getResponse, 200);
        JsonObject publicTicket = JsonHelper.parseObject(getResponse.body());
        for (String staffField : List.of("tags", "notes", "creatorUuid", "reportedPlayerUuid")) {
            assertFalse(publicTicket.has(staffField), "The public ticket must not carry " + staffField);
        }

        close(ticketId);
    }

    @Test
    void aTicketWithoutASubjectWaitsForItsForm() throws Exception {
        var response = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "creatorName", "PublicUser",
            "creatorUuid", testUuid
        ));
        JsonHelper.assertStatus(response, 201);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("ticketId"), "The response must carry the created id");
        String ticketId = json.get("ticketId").getAsString();
        assertEquals("unfinished", TestDatabase.getInstance().findTicketById(ticketId).getStatus());

        close(ticketId);
    }

    @Test
    void addReplyToTicket() throws Exception {
        var createResponse = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "subject", "Public API Test - reply",
            "creatorName", "PublicUser",
            "formData", BUG_ANSWERS
        ));
        JsonHelper.assertSuccess(createResponse);
        var created = JsonHelper.parseObject(createResponse.body());
        String ticketId = created.get("ticketId").getAsString();

        var response = api.recordPost("/v1/public/tickets/" + ticketId + "/replies", accessKey(created), Map.of(
            "name", "PublicUser",
            "content", "Public test reply"
        ));
        JsonHelper.assertStatus(response, 201);

        close(ticketId);
    }

    @Test
    void submitTicketForm() throws Exception {
        var createResponse = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "creatorName", "PublicUser",
            "creatorUuid", testUuid
        ));
        JsonHelper.assertSuccess(createResponse);
        var created = JsonHelper.parseObject(createResponse.body());
        String ticketId = created.get("ticketId").getAsString();

        var response = api.recordPost("/v1/public/tickets/" + ticketId + "/submit", accessKey(created), Map.of(
            "subject", "Submitted form test",
            "formData", BUG_ANSWERS
        ));
        JsonHelper.assertStatus(response, 200);

        close(ticketId);
    }

    @Test
    void requestVerification() throws Exception {
        var createResponse = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "subject", "Public API Test - verify",
            "creatorName", "PublicUser",
            "formData", BUG_ANSWERS,
            "emailAuthEnabled", true,
            "creatorEmail", "test@example.com"
        ));
        JsonHelper.assertSuccess(createResponse);
        String ticketId = JsonHelper.parseObject(createResponse.body()).get("ticketId").getAsString();

        var response = api.publicPost("/v1/public/tickets/" + ticketId + "/request-verification", Map.of());
        JsonHelper.assertStatus(response, 400);
        assertEquals("INVALID_ARGUMENT", JsonHelper.parseObject(response.body()).get("code").getAsString());

        close(ticketId);
    }

    @Test
    void verifyCodeForAnUnknownTicketIsNotFound() throws Exception {
        var response = api.publicPost("/v1/public/tickets/nonexistent-id/verify", Map.of(
            "code", "000000"
        ));
        assertEquals(404, response.statusCode());
    }

    @Test
    void createTicketRejectsInvalidEmail() throws Exception {
        var response = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "subject", "Public API Test - invalid email",
            "creatorName", "PublicUser",
            "creatorEmail", "asfas"
        ));

        JsonHelper.assertStatus(response, 400);
    }

    @Test
    void submitTicketFormRejectsInvalidEmail() throws Exception {
        var createResponse = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "creatorName", "PublicUser",
            "creatorUuid", testUuid
        ));
        JsonHelper.assertSuccess(createResponse);
        var created = JsonHelper.parseObject(createResponse.body());
        String ticketId = created.get("ticketId").getAsString();

        Map<String, Object> submission = Map.of(
            "subject", "Invalid email submit test",
            "creatorEmail", "asfas",
            "formData", Map.of("description", "Test submission"));
        String submitPath = "/v1/public/tickets/" + ticketId + "/submit";

        requireEmailForBugReports(true);
        try {
            var response = api.recordPost(submitPath, accessKey(created), submission);
            JsonHelper.assertStatus(response, 400);
            assertEquals(List.of("email"), refusedFields(response));
        } finally {
            requireEmailForBugReports(false);
        }

        var withoutEmailField = api.recordPost(submitPath, accessKey(created), submission);
        JsonHelper.assertStatus(withoutEmailField, 400);
        assertFalse(refusedFields(withoutEmailField).contains("email"));
        close(ticketId);
    }

    private static void requireEmailForBugReports(boolean required) throws Exception {
        JsonObject state = JsonHelper.parseObject(api.panelGet("/v1/panel/settings/ticket-forms").body());
        JsonObject forms = state.getAsJsonObject("data");
        forms.getAsJsonObject("bug").addProperty("requireEmail", required);
        JsonHelper.assertStatus(api.panelPatch("/v1/panel/settings/ticket-forms", Map.of(
            "expectedVersion", state.getAsJsonObject("_meta").get("version").getAsLong(),
            "settings", forms)), 200);
    }

    @Test
    void aSubmittedTicketNamesTheAnswersItMisses() throws Exception {
        var response = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "subject", "Public API Test - empty",
            "creatorName", "PublicUser",
            "formData", Map.of("1753243804677", "The lever is stuck")
        ));

        JsonHelper.assertStatus(response, 400);
        assertEquals(List.of("1753243846548", "1753243865490"), refusedFields(response));
    }

    @Test
    void aReportCannotBeOpenedFromTheWebsite() throws Exception {
        var response = api.publicPost("/v1/public/tickets", Map.of(
            "type", "player", "subject", "Fake report", "creatorName", "PublicUser"));

        JsonHelper.assertStatus(response, 400);
        assertEquals("REPORT_NEEDS_GAME", JsonHelper.parseObject(response.body()).get("code").getAsString());
    }

    private static List<String> refusedFields(HttpResponse<String> response) {
        return JsonHelper.parseObject(response.body()).getAsJsonArray("fieldViolations").asList().stream()
            .map(violation -> violation.getAsJsonObject().get("field").getAsString())
            .toList();
    }

    private static void close(String ticketId) throws Exception {
        JsonHelper.assertStatus(api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed")), 200);
    }

    private static String accessKey(JsonObject createdTicket) {
        String publicUrl = createdTicket.get("publicUrl").getAsString();
        return publicUrl.substring(publicUrl.indexOf("?key=") + "?key=".length());
    }
}
