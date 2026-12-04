package gg.modl.backend.panel;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.TestDataProvider;
import gg.modl.backend.support.TestDataProvider.PlayerInfo;
import gg.modl.backend.support.TestDatabase;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelPlayerApiTest {

    static ApiClient api;

    private static String testUuid;
    private static String testUsername;
    private static int testTypeOrdinal;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();

        PlayerInfo player = TestDataProvider.getPlayers().get(0);
        testUuid = player.uuid();
        testUsername = player.username();
        testTypeOrdinal = TestDataProvider.getPunishmentTypeForOfflinePlayers().ordinal();
    }

    @Test
    void searchPlayers() throws Exception {
        var response = api.panelGet("/v1/panel/players?search=" + testUsername);
        JsonHelper.assertStatus(response, 200);
        var arr = JsonHelper.parseArrayField(response.body(), "items");
        assertNotNull(arr);
    }

    @Test
    void getPlayerByUuid() throws Exception {
        var response = api.panelGet("/v1/panel/players/" + testUuid);
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void playerWriteRoutesOutsideLoginsAndImportsDoNotExist() throws Exception {
        String unknownUuid = "00000000-0000-4000-8000-000000000000";
        assertTrue(api.panelPost("/v1/panel/players", Map.of(
            "minecraftUuid", unknownUuid,
            "username", "ApiTestPlayer"
        )).statusCode() >= 400);
        assertTrue(api.panelPost("/v1/panel/players/" + testUuid + "/usernames", Map.of(
            "username", "TAlias"
        )).statusCode() >= 400);
        assertTrue(api.panelPost("/v1/panel/players/" + testUuid + "/ips", Map.of(
            "ipAddress", "203.0.113.7"
        )).statusCode() >= 400);
    }

    @Test
    void addNote() throws Exception {
        var response = api.panelPost("/v1/panel/players/" + testUuid + "/notes", Map.of(
            "text", "Panel API test note",
            "issuerName", "TestBot"
        ));
        JsonHelper.assertStatus(response, 200);

        // DB VERIFICATION: confirm note exists
        if (TestDatabase.isAvailable()) {
            var dbPlayer = TestDatabase.getInstance().findPlayerByUuid(testUuid);
            assertNotNull(dbPlayer, "Player should exist in DB");
            assertTrue(TestDatabase.getInstance().notesOf(dbPlayer).contains("Panel API test note"),
                "Should contain the panel test note");
        }
    }

    @Test
    void getActivePunishments() throws Exception {
        var response = api.panelGet("/v1/panel/players/" + testUuid + "/punishments/active");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void searchPunishments() throws Exception {
        var response = api.panelGet("/v1/panel/players/punishments/search?q=test&activeOnly=false");
        JsonHelper.assertStatus(response, 200);
        var body = JsonHelper.parseObject(response.body());
        assertTrue(!body.has("results") || body.get("results").isJsonArray());
    }

    @Test
    void getLinkedAccounts() throws Exception {
        var response = api.panelGet("/v1/panel/players/" + testUuid + "/linked");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void findLinked() throws Exception {
        var response = api.panelPost("/v1/panel/players/" + testUuid + "/find-linked", Map.of());
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void createPunishmentFromPanel() throws Exception {
        var response = api.panelPost("/v1/panel/players/" + testUuid + "/punishments", Map.of(
            "typeOrdinal", testTypeOrdinal,
            "reason", "Panel API test - auto cleanup",
            "duration", 60,
            "severity", "LOW",
            "issuerName", "TestBot"
        ));
        JsonHelper.assertStatus(response, 200);

        // Cleanup via minecraft pardon
        api.minecraftPost("/v1/minecraft/players/pardon", Map.of(
            "console", true,
            "playerName", testUsername,
            "issuerName", "TestBot",
            "reason", "Panel API test cleanup"
        ));
    }

    @Test
    void addPunishmentNote() throws Exception {
        // Create a punishment first
        var createResponse = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", testUuid,
            "issuerName", "TestBot",
            "console", true, "type_ordinal", testTypeOrdinal,
            "reason", "Panel API test - punishment note",
            "duration", 60,
            "severity", "LOW",
            "status", "ACTIVE"
        ));
        JsonHelper.assertStatus(createResponse, 200);
        String punishmentId = JsonHelper.parseObject(createResponse.body()).get("punishmentId").getAsString();

        var response = api.panelPost("/v1/panel/players/" + testUuid + "/punishments/" + punishmentId + "/notes", Map.of(
            "text", "Panel test note",
            "issuerName", "TestBot"
        ));
        JsonHelper.assertStatus(response, 200);

        // DB VERIFICATION: confirm note on punishment
        if (TestDatabase.isAvailable()) {
            var dbPunishment = TestDatabase.getInstance().findPunishmentInPlayer(testUuid, punishmentId);
            assertNotNull(dbPunishment, "Punishment should exist in DB");
            assertTrue(TestDatabase.getInstance().notesOf(dbPunishment).contains("Panel test note"),
                "Should contain the panel test note");
        }

        // Cleanup
        api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/pardon", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "reason", "cleanup"
        ));
    }

    @Test
    void getPunishmentById() throws Exception {
        // Create a punishment first
        var createResponse = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", testUuid,
            "issuerName", "TestBot",
            "console", true, "type_ordinal", testTypeOrdinal,
            "reason", "Panel API test - get by id",
            "duration", 60,
            "severity", "LOW",
            "status", "ACTIVE"
        ));
        JsonHelper.assertStatus(createResponse, 200);
        String punishmentId = JsonHelper.parseObject(createResponse.body()).get("punishmentId").getAsString();

        var response = api.panelGet("/v1/panel/players/punishments/" + punishmentId);
        JsonHelper.assertStatus(response, 200);

        // Cleanup
        api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/pardon", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "reason", "cleanup"
        ));
    }

    @Test
    void addEvidence() throws Exception {
        var createResponse = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", testUuid,
            "issuerName", "TestBot",
            "console", true, "type_ordinal", testTypeOrdinal,
            "reason", "Panel API test - evidence",
            "duration", 60,
            "severity", "LOW",
            "status", "ACTIVE"
        ));
        JsonHelper.assertStatus(createResponse, 200);
        String punishmentId = JsonHelper.parseObject(createResponse.body()).get("punishmentId").getAsString();

        var response = api.panelPost("/v1/panel/players/" + testUuid + "/punishments/" + punishmentId + "/evidence", Map.of(
            "url", "https://example.com/evidence.png",
            "type", "LINK",
            "issuerName", "TestBot"
        ));
        JsonHelper.assertStatus(response, 200);

        // DB VERIFICATION: confirm evidence added
        if (TestDatabase.isAvailable()) {
            var dbPunishment = TestDatabase.getInstance().findPunishmentInPlayer(testUuid, punishmentId);
            assertNotNull(dbPunishment, "Punishment should exist in DB");
            var evidence = TestDatabase.getInstance().evidenceUrlsOf(dbPunishment);
            assertFalse(evidence.isEmpty(), "Evidence list should not be empty");
        }

        // Cleanup
        api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/pardon", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "reason", "cleanup"
        ));
    }

    @Test
    void getLinkedBans() throws Exception {
        var createResponse = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", testUuid,
            "issuerName", "TestBot",
            "console", true, "type_ordinal", testTypeOrdinal,
            "reason", "Panel API test - linked bans",
            "duration", 60,
            "severity", "LOW",
            "status", "ACTIVE"
        ));
        JsonHelper.assertStatus(createResponse, 200);
        String punishmentId = JsonHelper.parseObject(createResponse.body()).get("punishmentId").getAsString();

        var response = api.panelGet("/v1/panel/players/punishments/" + punishmentId + "/linked-bans");
        JsonHelper.assertStatus(response, 200);

        // Cleanup
        api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/pardon", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "reason", "cleanup"
        ));
    }
}

