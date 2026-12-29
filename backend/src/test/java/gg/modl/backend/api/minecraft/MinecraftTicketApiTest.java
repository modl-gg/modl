package gg.modl.backend.api.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.TestDataProvider;
import gg.modl.backend.support.TestDataProvider.PlayerInfo;
import gg.modl.backend.support.TestDatabase;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class MinecraftTicketApiTest {
    private static final String TICKETS = "/v1/minecraft/tickets";
    private static final String ANOTHER_PLAYER = "9f1c1a52-7f0e-4a39-9a0b-3f5a2f3a7c11";

    static ApiClient api;

    private static String testUuid;
    private static String testUsername;

    private final List<String> created = new ArrayList<>();

    @BeforeAll
    static void setUp() {
        api = new ApiClient();

        PlayerInfo player = TestDataProvider.getPlayers().get(0);
        testUuid = player.uuid();
        testUsername = player.username();
    }

    @AfterEach
    void closeCreatedTickets() throws Exception {
        for (String ticketId : created) {
            JsonHelper.assertStatus(api.panelPatch("/v1/panel/tickets/" + ticketId, Map.of("status", "closed")), 200);
        }
    }

    @Test
    void aCreatedTicketIsStoredUnderItsCanonicalType() throws Exception {
        String ticketId = createTicket(TICKETS);

        assertEquals("bug", TestDatabase.getInstance().findTicketById(ticketId).getType());
    }

    @Test
    void anUnfinishedTicketIsStoredAsUnfinished() throws Exception {
        String ticketId = createTicket(TICKETS + "/unfinished");

        assertEquals("unfinished", TestDatabase.getInstance().findTicketById(ticketId).getStatus());
    }

    @Test
    void theListsAndTheDetailCarryTheTicket() throws Exception {
        String ticketId = createTicket(TICKETS);

        assertTrue(contains(getJson(TICKETS + "?limit=100").getAsJsonArray("tickets"), ticketId));
        assertTrue(contains(getJson(TICKETS + "/player/" + testUuid).getAsJsonArray("tickets"), ticketId));
        assertEquals(ticketId, getJson(TICKETS + "/" + ticketId).getAsJsonObject("ticket").get("id").getAsString());
    }

    @Test
    void theCreatorClaimsTheirOwnTicket() throws Exception {
        String ticketId = createTicket(TICKETS);

        HttpResponse<String> claimed = claim(ticketId, Map.of("playerUuid", testUuid, "playerName", testUsername));

        JsonHelper.assertStatus(claimed, 200);
        assertEquals(ticketId, JsonHelper.parseObject(claimed.body()).get("ticketId").getAsString());
    }

    @Test
    void anotherPlayerCannotClaimALinkedTicket() throws Exception {
        String ticketId = createTicket(TICKETS);
        String accessKey = TestDatabase.getInstance().findTicketById(ticketId).getPublicAccessKey();

        assertRefused(claim(ticketId, Map.of("playerUuid", ANOTHER_PLAYER, "playerName", "Another")), 404, "NOT_FOUND");
        assertRefused(claim(ticketId, Map.of("playerUuid", ANOTHER_PLAYER, "playerName", "Another", "accessKey", accessKey)),
            409, "ALREADY_LINKED");
        assertEquals(testUuid, TestDatabase.getInstance().findTicketById(ticketId).getCreatorUuid());
    }

    private String createTicket(String path) throws Exception {
        HttpResponse<String> response = api.minecraftPost(path, Map.of(
            "creatorUuid", testUuid,
            "creatorName", testUsername,
            "type", "bug_report",
            "subject", "API Test Ticket - auto cleanup",
            "description", "This ticket was created by an automated API test."
        ));
        JsonHelper.assertStatus(response, 200);
        String ticketId = JsonHelper.parseObject(response.body()).get("ticketId").getAsString();
        created.add(ticketId);
        return ticketId;
    }

    private static HttpResponse<String> claim(String ticketId, Map<String, String> request) throws Exception {
        return api.minecraftPost(TICKETS + "/" + ticketId + "/claim", request);
    }

    private static void assertRefused(HttpResponse<String> response, int status, String code) {
        JsonHelper.assertStatus(response, status);
        assertEquals(code, JsonHelper.parseObject(response.body()).get("code").getAsString());
    }

    private static JsonObject getJson(String path) throws Exception {
        HttpResponse<String> response = api.minecraftGet(path);
        JsonHelper.assertStatus(response, 200);
        return JsonHelper.parseObject(response.body());
    }

    private static boolean contains(JsonArray tickets, String ticketId) {
        return tickets.asList().stream().anyMatch(ticket -> ticketId.equals(ticket.getAsJsonObject().get("id").getAsString()));
    }
}
