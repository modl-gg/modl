package gg.modl.backend.api.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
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
class MinecraftStatWipeApiTest {

    static ApiClient api;
    private static String testUuid;
    private static int testTypeOrdinal;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();

        PlayerInfo player = TestDataProvider.getPlayerWithPunishments();
        testUuid = player.uuid();
        testTypeOrdinal = TestDataProvider.getPunishmentTypeForOfflinePlayers().ordinal();
    }

    @Test
    void statWipeAcknowledgeOfAPunishmentStillInForceIsIgnored() throws Exception {
        var createResponse = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", testUuid,
            "issuerName", "TestBot",
            "console", true, "type_ordinal", testTypeOrdinal,
            "reason", "API Test - stat wipe acknowledge",
            "duration", 60,
            "severity", "LOW",
            "status", "ACTIVE",
            "data", Map.of("wipeAfterExpiry", true)
        ));
        JsonHelper.assertStatus(createResponse, 200);
        String punishmentId = JsonHelper.parseObject(createResponse.body()).get("punishmentId").getAsString();

        var ackResponse = api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/stat-wipe-acknowledge", Map.of(
            "punishmentId", punishmentId,
            "serverName", "TestServer",
            "success", true
        ));
        JsonHelper.assertStatus(ackResponse, 200);
        var ackJson = JsonHelper.parseObject(ackResponse.body());
        assertEquals("No stat wipe is due for this punishment", ackJson.get("message").getAsString());

        var dbPunishment = TestDatabase.getInstance().findPunishmentInPlayer(testUuid, punishmentId);
        assertNotNull(dbPunishment, "Punishment should exist in DB");
        assertNull(dbPunishment.getStatWipeCompletedAt(), "a stat wipe of a punishment still in force is not done");

        api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/pardon", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "reason", "API test cleanup"
        ));
    }

    @Test
    void statWipeAcknowledgeReturnsNotFoundForInvalidId() throws Exception {
        var ackResponse = api.minecraftPost("/v1/minecraft/punishments/nonexistent-id/stat-wipe-acknowledge", Map.of(
            "punishmentId", "nonexistent-id",
            "serverName", "TestServer",
            "success", true
        ));
        JsonHelper.assertStatus(ackResponse, 404);
    }

    @Test
    void statWipeAcknowledgeIgnoresWhenWipeDisabled() throws Exception {
        var createResponse = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", testUuid,
            "issuerName", "TestBot",
            "console", true, "type_ordinal", testTypeOrdinal,
            "reason", "API Test - stat wipe disabled",
            "duration", 60,
            "severity", "LOW",
            "status", "ACTIVE"
        ));
        JsonHelper.assertStatus(createResponse, 200);
        String punishmentId = JsonHelper.parseObject(createResponse.body()).get("punishmentId").getAsString();

        var ackResponse = api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/stat-wipe-acknowledge", Map.of(
            "punishmentId", punishmentId,
            "serverName", "TestServer",
            "success", true
        ));
        JsonHelper.assertStatus(ackResponse, 200);
        var ackJson = JsonHelper.parseObject(ackResponse.body());
        assertEquals("Stat wipe no longer enabled for this punishment", ackJson.get("message").getAsString());

        api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/pardon", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "reason", "API test cleanup"
        ));
    }

    @Test
    void toggleStatWipeThenAcknowledge() throws Exception {
        var createResponse = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", testUuid,
            "issuerName", "TestBot",
            "console", true, "type_ordinal", DefaultPunishmentTypes.MANUAL_BAN_ORDINAL,
            "reason", "API Test - toggle then ack",
            "duration", 60,
            "severity", "LOW",
            "status", "ACTIVE"
        ));
        JsonHelper.assertStatus(createResponse, 200);
        String punishmentId = JsonHelper.parseObject(createResponse.body()).get("punishmentId").getAsString();

        var toggleResponse = api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/toggle", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "option", "STAT_WIPE",
            "enabled", true
        ));
        JsonHelper.assertStatus(toggleResponse, 200);

        var ackResponse = api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/stat-wipe-acknowledge", Map.of(
            "punishmentId", punishmentId,
            "serverName", "TestServer",
            "success", true
        ));
        JsonHelper.assertStatus(ackResponse, 200);

        var dbPunishment = TestDatabase.getInstance().findPunishmentInPlayer(testUuid, punishmentId);
        assertNotNull(dbPunishment, "Punishment should exist");
        assertTrue(dbPunishment.getWipeAfterExpiry(), "wipeAfterExpiry should be true");
        assertNull(dbPunishment.getStatWipeCompletedAt(), "the wipe is not due while the ban is in force");

        api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/pardon", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "reason", "API test cleanup"
        ));
    }
}
