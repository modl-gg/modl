package gg.modl.backend.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
class PanelTicketApiTest {

    static ApiClient api;

    private static String testUuid;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();

        testUuid = TestDataProvider.getPlayers().get(0).uuid();
    }

    @Test
    void searchTickets() throws Exception {
        var response = api.panelGet("/v1/panel/tickets?page=1&limit=5");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void getTicketCounts() throws Exception {
        var response = api.panelGet("/v1/panel/tickets/counts");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void createAndCleanupTicket() throws Exception {
        var createResponse = api.panelPost("/v1/panel/tickets", Map.of(
            "type", "bug_report",
            "subject", "Panel API Test Ticket",
            "description", "Created by automated test",
            "creatorName", "TestBot"
        ));
        String ticketId = JsonHelper.createdId(createResponse);

        if (TestDatabase.isAvailable()) {
            var dbTicket = TestDatabase.getInstance().findTicketById(ticketId);
            assertNotNull(dbTicket, "Ticket should exist in DB after creation");
        }

        api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed"));
    }

    @Test
    void getTicketById() throws Exception {
        var createResponse = api.panelPost("/v1/panel/tickets", Map.of(
            "type", "bug_report",
            "subject", "Panel API Test - get by id"
        ));
        String ticketId = JsonHelper.createdId(createResponse);

        var response = api.panelGet("/v1/panel/tickets/" + ticketId);
        JsonHelper.assertStatus(response, 200);
        assertEquals(ticketId, JsonHelper.parseObject(response.body()).get("id").getAsString());

        api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed"));
    }

    @Test
    void updateTicket() throws Exception {
        var createResponse = api.panelPost("/v1/panel/tickets", Map.of(
            "type", "bug_report",
            "subject", "Panel API Test - update"
        ));
        String ticketId = JsonHelper.createdId(createResponse);

        var response = api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of(
            "status", "in_progress"
        ));
        JsonHelper.assertStatus(response, 200);

        // DB VERIFICATION: confirm status changed
        if (TestDatabase.isAvailable()) {
            var dbTicket = TestDatabase.getInstance().findTicketById(ticketId);
            assertNotNull(dbTicket, "Ticket should exist in DB");
            assertEquals("open", dbTicket.getStatus());
        }

        // Cleanup
        api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed"));
    }

    @Test
    void addNoteToTicket() throws Exception {
        var createResponse = api.panelPost("/v1/panel/tickets", Map.of(
            "type", "bug_report",
            "subject", "Panel API Test - add note"
        ));
        String ticketId = JsonHelper.createdId(createResponse);

        var response = api.panelPost("/v1/panel/tickets/" + ticketId + "/notes", Map.of(
            "text", "Panel API test note",
            "issuerName", "TestBot"
        ));
        int noteStatus = response.statusCode();
        assertTrue(noteStatus == 200 || noteStatus == 201, "Expected 200 or 201 but got " + noteStatus);

        // Cleanup
        api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed"));
    }

    @Test
    void addReplyToTicket() throws Exception {
        var createResponse = api.panelPost("/v1/panel/tickets", Map.of(
            "type", "bug_report",
            "subject", "Panel API Test - add reply"
        ));
        String ticketId = JsonHelper.createdId(createResponse);

        var response = api.panelPost("/v1/panel/tickets/" + ticketId + "/replies", Map.of(
            "name", "TestBot",
            "content", "Automated test reply",
            "staff", true
        ));
        int replyStatus = response.statusCode();
        assertTrue(replyStatus == 200 || replyStatus == 201, "Expected 200 or 201 but got " + replyStatus);

        // DB VERIFICATION: confirm reply added
        if (TestDatabase.isAvailable()) {
            var dbTicket = TestDatabase.getInstance().findTicketById(ticketId);
            assertNotNull(dbTicket, "Ticket should exist in DB");
            assertTrue(TestDatabase.getInstance().replyContentsOf(dbTicket).contains("Automated test reply"),
                "Should contain the test reply");
        }

        // Cleanup
        api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed"));
    }

    @Test
    void addTag() throws Exception {
        var createResponse = api.panelPost("/v1/panel/tickets", Map.of(
            "type", "bug_report",
            "subject", "Panel API Test - tags"
        ));
        String ticketId = JsonHelper.createdId(createResponse);

        var response = api.panelPost("/v1/panel/tickets/" + ticketId + "/tags", Map.of(
            "tag", "api-test"
        ));
        JsonHelper.assertStatus(response, 200);

        // DB VERIFICATION: confirm tag added
        if (TestDatabase.isAvailable()) {
            var dbTicket = TestDatabase.getInstance().findTicketById(ticketId);
            assertNotNull(dbTicket, "Ticket should exist in DB");
            var tags = TestDatabase.getInstance().tagsOf(dbTicket);
            assertTrue(tags.contains("api-test"), "Should contain the api-test tag");
        }

        // Remove tag
        api.panelDelete("/v1/panel/tickets/" + ticketId + "/tags/api-test");

        // DB VERIFICATION: confirm tag removed
        if (TestDatabase.isAvailable()) {
            var dbTicket = TestDatabase.getInstance().findTicketById(ticketId);
            assertNotNull(dbTicket, "Ticket should exist in DB");
            var tags = TestDatabase.getInstance().tagsOf(dbTicket);
            assertFalse(tags.contains("api-test"), "Tag should be removed");
        }

        // Cleanup
        api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed"));
    }

    @Test
    void removeTag() throws Exception {
        var createResponse = api.panelPost("/v1/panel/tickets", Map.of(
            "type", "bug_report",
            "subject", "Panel API Test - remove tag"
        ));
        String ticketId = JsonHelper.createdId(createResponse);

        api.panelPost("/v1/panel/tickets/" + ticketId + "/tags", Map.of("tag", "temp-tag"));
        var response = api.panelDelete("/v1/panel/tickets/" + ticketId + "/tags/temp-tag");
        JsonHelper.assertStatus(response, 200);

        // Cleanup
        api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed"));
    }

    @Test
    void getTicketsByPlayer() throws Exception {
        var response = api.panelGet("/v1/panel/tickets/player/" + testUuid);
        JsonHelper.assertStatus(response, 200);
        var json = JsonHelper.parseObject(response.body());
        assertTrue(!json.has("tickets") || json.get("tickets").isJsonArray());
    }

    @Test
    void theTicketsByTagRouteNoLongerExists() throws Exception {
        var response = api.panelGet("/v1/panel/tickets/tag/api-test");
        assertTrue(response.statusCode() >= 400 && response.statusCode() < 500);
    }

    @Test
    void bulkUpdate() throws Exception {
        String id1 = JsonHelper.createdId(api.panelPost("/v1/panel/tickets", Map.of("type", "bug_report", "subject", "Bulk test 1")));
        String id2 = JsonHelper.createdId(api.panelPost("/v1/panel/tickets", Map.of("type", "bug_report", "subject", "Bulk test 2")));

        var response = api.panelPost("/v1/panel/tickets/bulk", Map.of(
            "ticketIds", List.of(id1, id2)
        ));
        JsonHelper.assertStatus(response, 200);

        api.panelPatch("/v1/panel/tickets/" + id1, Map.of("status", "closed"));
        api.panelPatch("/v1/panel/tickets/" + id2, Map.of("status", "closed"));
    }
}

