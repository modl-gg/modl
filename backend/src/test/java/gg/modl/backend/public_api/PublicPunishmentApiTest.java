package gg.modl.backend.public_api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.modl.backend.appeal.service.PunishmentNotStartedException;
import gg.modl.backend.settings.data.DefaultPunishmentTypes;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PublicPunishmentApiTest {

    static ApiClient api;

    private static final String TEST_UUID = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
    private static final long ONE_HOUR_MS = 3_600_000L;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void appealInfoOfAPunishmentNotStartedIsRefused() throws Exception {
        String punishmentId = createBan("Public appeal info test, not started");

        var response = api.publicGet("/v1/public/punishment/" + punishmentId + "/appeal-info");
        JsonHelper.assertStatus(response, 400);
        assertEquals(PunishmentNotStartedException.MACHINE_CODE,
            JsonHelper.parseObject(response.body()).get("code").getAsString());

        pardon(punishmentId);
    }

    @Test
    void appealInfoOfAStartedPunishmentIsReturned() throws Exception {
        String punishmentId = createBan("Public appeal info test, started");
        JsonHelper.assertStatus(api.minecraftPost("/v1/minecraft/punishments/acknowledge", Map.of(
            "punishmentId", punishmentId,
            "playerUuid", TEST_UUID,
            "executedAt", "2026-01-01T00:00:00Z",
            "success", true)), 200);

        var response = api.publicGet("/v1/public/punishment/" + punishmentId + "/appeal-info");
        JsonHelper.assertStatus(response, 200);
        assertEquals(punishmentId, JsonHelper.parseObject(response.body()).get("id").getAsString());

        pardon(punishmentId);
    }

    private static String createBan(String reason) throws Exception {
        var createResponse = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", TEST_UUID,
            "issuerName", "TestBot",
            "console", true,
            "type_ordinal", DefaultPunishmentTypes.MANUAL_BAN_ORDINAL,
            "reason", reason,
            "duration", ONE_HOUR_MS,
            "severity", "LOW",
            "status", "ACTIVE"
        ));
        JsonHelper.assertStatus(createResponse, 200);
        return JsonHelper.parseObject(createResponse.body()).get("punishmentId").getAsString();
    }

    private static void pardon(String punishmentId) throws Exception {
        JsonHelper.assertStatus(api.minecraftPost("/v1/minecraft/punishments/" + punishmentId + "/pardon", Map.of(
            "console", true,
            "issuerName", "TestBot",
            "reason", "cleanup"
        )), 200);
    }
}

