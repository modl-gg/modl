package gg.modl.backend.public_api;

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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PublicTicketApiTest {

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
            "creatorUuid", testUuid
        ));
        JsonHelper.assertStatus(createResponse, 201);

        var json = JsonHelper.parseObject(createResponse.body());
        assertTrue(json.has("ticketId"));
        String ticketId = json.get("ticketId").getAsString();
        String accessKey = accessKey(json);

        if (TestDatabase.isAvailable()) {
            var dbTicket = TestDatabase.getInstance().findTicketById(ticketId);
            assertNotNull(dbTicket, "Ticket should exist in DB after public creation");
            assertEquals("bug", dbTicket.getType());
        }

        var bareIdResponse = api.publicGet("/v1/public/tickets/" + ticketId);
        JsonHelper.assertStatus(bareIdResponse, 403);

        JsonHelper.assertStatus(api.panelPost("/v1/panel/tickets/" + ticketId + "/tags", Map.of("tag", "staff-only")), 200);

        var getResponse = api.publicGet("/v1/public/tickets/" + ticketId + "?token=" + accessKey);
        JsonHelper.assertStatus(getResponse, 200);
        JsonObject publicTicket = JsonHelper.parseObject(getResponse.body());
        for (String staffField : List.of("tags", "notes", "creatorUuid", "reportedPlayerUuid")) {
            assertFalse(publicTicket.has(staffField), "The public ticket must not carry " + staffField);
        }

        close(ticketId);
    }

    @Test
    void createUnfinishedTicket() throws Exception {
        var response = api.publicPost("/v1/public/tickets/unfinished", Map.of(
            "type", "bug_report",
            "creatorName", "PublicUser",
            "creatorUuid", testUuid
        ));
        JsonHelper.assertStatus(response, 201);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("ticketId"), "The response must carry the created id");

        close(json.get("ticketId").getAsString());
    }

    @Test
    void getTicketStatus() throws Exception {
        var createResponse = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "subject", "Public API Test - status",
            "creatorUuid", testUuid
        ));
        JsonHelper.assertSuccess(createResponse);
        var created = JsonHelper.parseObject(createResponse.body());
        String ticketId = created.get("ticketId").getAsString();

        var response = api.publicGet("/v1/public/tickets/" + ticketId + "/status?token=" + accessKey(created));
        JsonHelper.assertStatus(response, 200);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(json.has("status"));

        close(ticketId);
    }

    @Test
    void addReplyToTicket() throws Exception {
        var createResponse = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "subject", "Public API Test - reply",
            "creatorUuid", testUuid
        ));
        JsonHelper.assertSuccess(createResponse);
        var created = JsonHelper.parseObject(createResponse.body());
        String ticketId = created.get("ticketId").getAsString();

        var response = api.publicPost("/v1/public/tickets/" + ticketId + "/replies?token=" + accessKey(created), Map.of(
            "name", "PublicUser",
            "content", "Public test reply"
        ));
        JsonHelper.assertStatus(response, 201);

        close(ticketId);
    }

    @Test
    void submitTicketForm() throws Exception {
        var createResponse = api.publicPost("/v1/public/tickets/unfinished", Map.of(
            "type", "bug_report",
            "creatorUuid", testUuid
        ));
        JsonHelper.assertSuccess(createResponse);
        var created = JsonHelper.parseObject(createResponse.body());
        String ticketId = created.get("ticketId").getAsString();

        var response = api.publicPost("/v1/public/tickets/" + ticketId + "/submit?token=" + accessKey(created), Map.of(
            "subject", "Submitted form test",
            "description", "Test submission"
        ));
        JsonHelper.assertStatus(response, 200);

        close(ticketId);
    }

    @Test
    void requestVerification() throws Exception {
        var createResponse = api.publicPost("/v1/public/tickets", Map.of(
            "type", "bug_report",
            "subject", "Public API Test - verify",
            "creatorUuid", testUuid,
            "emailAuthEnabled", true,
            "creatorEmail", "test@example.com"
        ));
        JsonHelper.assertSuccess(createResponse);
        String ticketId = JsonHelper.parseObject(createResponse.body()).get("ticketId").getAsString();

        var response = api.publicPost("/v1/public/tickets/" + ticketId + "/request-verification", Map.of());
        int verifyStatus = response.statusCode();
        assertTrue(verifyStatus == 200 || verifyStatus == 400,
            "Expected 200 or 400 (email delivery off) but got " + verifyStatus);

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
        var createResponse = api.publicPost("/v1/public/tickets/unfinished", Map.of(
            "type", "bug_report",
            "creatorUuid", testUuid
        ));
        JsonHelper.assertSuccess(createResponse);
        var created = JsonHelper.parseObject(createResponse.body());
        String ticketId = created.get("ticketId").getAsString();

        var response = api.publicPost("/v1/public/tickets/" + ticketId + "/submit?token=" + accessKey(created), Map.of(
            "subject", "Invalid email submit test",
            "creatorEmail", "asfas",
            "formData", Map.of("description", "Test submission")
        ));

        JsonHelper.assertStatus(response, 400);
        close(ticketId);
    }

    private static void close(String ticketId) throws Exception {
        JsonHelper.assertStatus(api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed")), 200);
    }

    private static String accessKey(JsonObject createdTicket) {
        String publicUrl = createdTicket.get("publicUrl").getAsString();
        return publicUrl.substring(publicUrl.indexOf("?key=") + "?key=".length());
    }
}
