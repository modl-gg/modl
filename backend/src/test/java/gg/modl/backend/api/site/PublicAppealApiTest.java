package gg.modl.backend.api.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.TestDataProvider;
import gg.modl.backend.support.TestDatabase;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PublicAppealApiTest {

    private static final long ONE_HOUR_MS = 3_600_000L;

    static ApiClient api;

    private static String testUuid;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();

        testUuid = TestDataProvider.getPlayers().get(0).uuid();
    }

    @Test
    void getAppeal() throws Exception {
        var response = api.publicGet("/v1/public/appeals/nonexistent-appeal-id");
        assertEquals(404, response.statusCode());
    }

    @Test
    void createAndGetAppeal() throws Exception {
        var createPunishment = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", testUuid,
            "issuerName", "TestBot",
            "console", true, "type_ordinal", DefaultPunishmentTypes.MANUAL_BAN_ORDINAL,
            "reason", "Public appeal test",
            "duration", ONE_HOUR_MS,
            "severity", "LOW",
            "status", "ACTIVE"
        ));
        JsonHelper.assertStatus(createPunishment, 200);
        String punishmentId = JsonHelper.parseObject(createPunishment.body()).get("punishmentId").getAsString();
        JsonHelper.assertStatus(api.minecraftPost("/v1/minecraft/punishments/acknowledge", Map.of(
            "punishmentId", punishmentId,
            "playerUuid", testUuid,
            "executedAt", "2026-01-01T00:00:00Z",
            "success", true)), 200);

        Map<String, Object> appeal = Map.of(
            "punishmentId", punishmentId,
            "playerUuid", testUuid,
            "email", "test@example.com",
            "additionalData", Map.of("why", "API test appeal - auto cleanup")
        );
        var withoutCode = api.publicPost("/v1/public/appeals", appeal);
        assertEquals(400, withoutCode.statusCode());
        assertEquals("APPEAL_CODE_REQUIRED", JsonHelper.parseObject(withoutCode.body()).get("code").getAsString());

        var codeRequest = api.publicPost("/v1/public/appeals/codes", Map.of("punishmentId", punishmentId));
        JsonHelper.assertStatus(codeRequest, 200);
        assertFalse(JsonHelper.parseObject(codeRequest.body()).has("code"), "The answer must not carry the code");
        Map<String, Object> withCode = new HashMap<>(appeal);
        withCode.put("code", TestDatabase.getInstance().findAppealCode(punishmentId));

        var createAppeal = api.publicPost("/v1/public/appeals", withCode);
        JsonHelper.assertStatus(createAppeal, 201);
        var json = JsonHelper.parseObject(createAppeal.body());
        assertTrue(json.has("appealId"), "The response must carry the created id");
        String appealId = json.get("appealId").getAsString();

        var dbTicket = TestDatabase.getInstance().findTicketById(appealId);
        assertNotNull(dbTicket, "Appeal should exist in DB (tickets table) after creation");
        assertEquals("appeal", dbTicket.getType());

        var bareIdGet = api.publicGet("/v1/public/appeals/" + appealId);
        assertEquals(403, bareIdGet.statusCode());
        assertTrue(JsonHelper.parseObject(bareIdGet.body()).get("requiresVerification").getAsBoolean());
        assertEquals("RECORD_VERIFICATION_REQUIRED", JsonHelper.parseObject(bareIdGet.body()).get("code").getAsString());

        JsonHelper.assertStatus(api.panelPost("/v1/panel/tickets/" + appealId + "/tags", Map.of("tag", "staff-only")), 200);

        String publicUrl = json.get("publicUrl").getAsString();
        String accessKey = publicUrl.substring(publicUrl.indexOf("?key=") + "?key=".length());
        var keyedGet = api.recordGet("/v1/public/appeals/" + appealId, accessKey);
        JsonHelper.assertStatus(keyedGet, 200);
        JsonObject publicAppeal = JsonHelper.parseObject(keyedGet.body());
        assertEquals(appealId, publicAppeal.get("id").getAsString());
        for (String staffField : List.of("tags", "notes", "creatorUuid")) {
            assertFalse(publicAppeal.has(staffField), "The public appeal must not carry " + staffField);
        }

        var invalidCodeVerify = api.publicPost("/v1/public/appeals/" + appealId + "/verify", Map.of("code", "000000"));
        assertEquals(403, invalidCodeVerify.statusCode());
        assertEquals("VERIFICATION_CODE_INVALID", JsonHelper.parseObject(invalidCodeVerify.body()).get("code").getAsString());

        JsonHelper.assertStatus(api.panelPatch("/v1/panel/tickets/" + appealId, Map.of("status", "closed")), 200);
        JsonHelper.assertStatus(api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/pardon", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "reason", "cleanup"
        )), 200);
    }

    @Test
    void replyToAppeal() throws Exception {
        var response = api.publicPost("/v1/public/appeals/nonexistent-appeal-id/replies", Map.of(
            "name", "PublicUser",
            "content", "Test reply",
            "type", "player",
            "staff", false
        ));
        assertEquals(404, response.statusCode());
    }
}

