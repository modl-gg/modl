package gg.modl.backend.api.panel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.ControllerRoutes;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.JsonLists;
import gg.modl.backend.support.TestDataProvider;
import gg.modl.backend.support.TestDataProvider.PlayerInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelTicketApiTest {
    private static final String TICKETS = "/v1/panel/tickets";

    static ApiClient api;

    private static PlayerInfo creator;

    private final List<String> opened = new ArrayList<>();

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
        creator = TestDataProvider.getPlayers().getFirst();
    }

    @AfterEach
    void closeTickets() throws Exception {
        for (String id : opened) {
            JsonHelper.assertStatus(api.panelPatch(TICKETS + "/" + id, Map.of("status", "closed")), 200);
        }
    }

    @Test
    void theListShowsATicketAndCountsOpenAndClosedOnes() throws Exception {
        JsonObject before = JsonHelper.parseObject(api.panelGet(TICKETS + "?page=1&limit=5").body());
        String id = open("Panel API Test - list");

        var response = api.panelGet(TICKETS + "?page=1&limit=5");

        assertThat(JsonLists.texts(JsonLists.listed(response, "tickets"), "id")).contains(id);
        JsonObject after = JsonHelper.parseObject(response.body());
        assertEquals(before.get("open").getAsLong() + 1, after.get("open").getAsLong());
        assertEquals(before.get("closed").getAsLong(), after.get("closed").getAsLong());
    }

    @Test
    void aTicketIsReadById() throws Exception {
        String id = open("Panel API Test - get by id");

        JsonObject ticket = ticket(id);

        assertEquals(id, ticket.get("id").getAsString());
        assertEquals("Panel API Test - get by id", ticket.get("subject").getAsString());
        assertEquals("open", ticket.get("status").getAsString());
    }

    @Test
    void aClosedTicketReadsBackAsClosed() throws Exception {
        String id = open("Panel API Test - close");

        JsonHelper.assertStatus(api.panelPatch(TICKETS + "/" + id, Map.of("status", "closed")), 200);

        assertEquals("closed", ticket(id).get("status").getAsString());
    }

    @Test
    void aNoteIsStoredOnTheTicket() throws Exception {
        String id = open("Panel API Test - add note");

        JsonHelper.assertStatus(api.panelPost(TICKETS + "/" + id + "/notes", Map.of("text", "Panel API test note")), 201);

        assertThat(JsonLists.texts(JsonLists.objects(ticket(id), "notes"), "text")).containsExactly("Panel API test note");
    }

    @Test
    void aReplyIsStoredAsAStaffMessage() throws Exception {
        String id = open("Panel API Test - add reply");

        JsonHelper.assertStatus(api.panelPost(TICKETS + "/" + id + "/replies", Map.of("content", "Automated test reply")), 201);

        JsonObject reply = JsonLists.named(JsonLists.objects(ticket(id), "messages"), "content", "Automated test reply");
        assertTrue(reply.get("staff").getAsBoolean());
    }

    @Test
    void aTagIsAddedAndRemoved() throws Exception {
        String id = open("Panel API Test - tags");

        JsonHelper.assertStatus(api.panelPost(TICKETS + "/" + id + "/tags", Map.of("tag", "api-test")), 200);
        assertTrue(tagsOf(id).contains(new JsonPrimitive("api-test")));

        JsonHelper.assertStatus(api.panelDelete(TICKETS + "/" + id + "/tags/api-test"), 200);
        assertFalse(tagsOf(id).contains(new JsonPrimitive("api-test")));
    }

    @Test
    void theTicketsOfAPlayerAreListed() throws Exception {
        String id = open("Panel API Test - by player");

        var response = api.panelGet(TICKETS + "/player/" + creator.uuid());

        assertThat(JsonLists.texts(JsonLists.listed(response, "tickets"), "id")).contains(id);
    }

    @Test
    void aBulkUpdateLocksEveryNamedTicket() throws Exception {
        List<String> ids = List.of(open("Bulk test 1"), open("Bulk test 2"));

        var response = api.panelPost(TICKETS + "/bulk", Map.of("ticketIds", ids, "locked", true));

        JsonHelper.assertStatus(response, 200);
        assertEquals(2, JsonHelper.parseObject(response.body()).get("updated").getAsInt());
        for (String id : ids) {
            assertTrue(ticket(id).get("locked").getAsBoolean());
        }
    }

    @Test
    void removedTicketRoutesHaveNoHandler() throws Exception {
        assertThat(ControllerRoutes.linesUnder(TICKETS))
            .contains("GET " + TICKETS)
            .doesNotContain("POST " + TICKETS, "GET " + TICKETS + "/counts", "GET " + TICKETS + "/tag/{tag}");
    }

    private String open(String subject) throws Exception {
        var created = api.minecraftPost("/v1/minecraft/tickets", Map.of(
            "creatorUuid", creator.uuid(),
            "creatorName", creator.username(),
            "type", "bug_report",
            "subject", subject));
        JsonHelper.assertStatus(created, 200);
        String id = JsonHelper.parseObject(created.body()).get("ticketId").getAsString();
        opened.add(id);
        return id;
    }

    private static JsonObject ticket(String id) throws Exception {
        var response = api.panelGet(TICKETS + "/" + id);
        JsonHelper.assertStatus(response, 200);
        return JsonHelper.parseObject(response.body());
    }

    private static JsonArray tagsOf(String id) throws Exception {
        return ticket(id).getAsJsonArray("tags");
    }
}
