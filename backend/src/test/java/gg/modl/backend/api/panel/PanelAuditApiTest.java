package gg.modl.backend.api.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.StaffSessions;
import gg.modl.backend.support.TestDataProvider;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelAuditApiTest {
    private static final String PUNISHMENTS = "/v1/panel/audit/punishments/";
    private static final String MISSING_PUNISHMENT = "NOTFOUND";
    private static final int GAME_TRADING = 15;
    private static final int ACCOUNT_ABUSE = 16;
    private static final int SYSTEMS_ABUSE = 17;
    private static final long ONE_DAY = Duration.ofDays(1).toMillis();
    private static final long TWO_DAYS = Duration.ofDays(2).toMillis();

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void aRollbackEndsThePunishmentWithItsReasonAndIsLogged() throws Exception {
        String id = punish(SYSTEMS_ABUSE);

        var response = api.panelPost(PUNISHMENTS + id + "/rollback", Map.of("reason", "issued by mistake"));

        JsonHelper.assertStatus(response, 200);
        JsonObject punishment = punishment(id);
        assertFalse(punishment.get("active").getAsBoolean());
        assertEquals("issued by mistake", modification(punishment, "ROLLBACK").get("reason").getAsString());
        assertTrue(loggedDescriptions().anyMatch(description -> description.startsWith("Rolled back Systems Abuse for ")));
    }

    @Test
    void aRollbackOfAnUnknownPunishmentIsNotFound() throws Exception {
        var response = api.panelPost(PUNISHMENTS + MISSING_PUNISHMENT + "/rollback", Map.of("reason", "issued by mistake"));

        assertCode(response, 404, "NOT_FOUND");
    }

    @Test
    void aBulkPardonEndsEveryPunishmentOfTheTypeOnceWithTheReason() throws Exception {
        List<String> ids = List.of(punish(ACCOUNT_ABUSE), punish(ACCOUNT_ABUSE));
        Map<String, Object> request = Map.of("typeOrdinals", List.of(ACCOUNT_ABUSE), "reason", "the rule was removed");

        assertEquals(2, affectedBy(api.panelPost(PUNISHMENTS + "bulk-pardon", request)));

        for (String id : ids) {
            JsonObject punishment = punishment(id);
            assertFalse(punishment.get("active").getAsBoolean());
            assertEquals("the rule was removed", modification(punishment, "MANUAL_PARDON").get("reason").getAsString());
        }
        assertEquals(2, loggedDescriptions()
            .filter(description -> description.startsWith("Bulk pardon: Account Abuse for ")).count());
        assertEquals(0, affectedBy(api.panelPost(PUNISHMENTS + "bulk-pardon", request)));
    }

    @Test
    void aBulkExpiryChangeSetsTheLengthAndKeepsTheReason() throws Exception {
        String id = punish(GAME_TRADING);
        try {
            assertEquals(1, affectedBy(api.panelPost(PUNISHMENTS + "bulk-set-expiration", Map.of(
                "typeOrdinals", List.of(GAME_TRADING), "reason", "new policy", "newDurationMs", TWO_DAYS))));

            JsonObject change = modification(punishment(id), "MANUAL_DURATION_CHANGE");
            assertEquals("new policy", change.get("reason").getAsString());
            assertEquals(TWO_DAYS, change.get("effectiveDuration").getAsLong());
            assertTrue(loggedDescriptions()
                .anyMatch(description -> description.startsWith("Bulk duration change: Game Trading for ")));
        } finally {
            JsonHelper.assertStatus(api.panelPost(PUNISHMENTS + id + "/rollback", Map.of("reason", "test cleanup")), 200);
        }
    }

    @Test
    void aStaffMemberWhoIsNotTheOwnerCannotChangePunishmentsInBulk() throws Exception {
        ApiClient admin = StaffSessions.joinAndSignIn(api, "audit-admin@example.com", "Admin");
        Map<String, Object> bulk = Map.of("typeOrdinals", List.of(GAME_TRADING), "reason", "no", "newDurationMs", ONE_DAY);

        assertCode(admin.panelPost(PUNISHMENTS + MISSING_PUNISHMENT + "/rollback", Map.of("reason", "no")), 403, "PERMISSION_DENIED");
        assertCode(admin.panelPost(PUNISHMENTS + "bulk-pardon", bulk), 403, "PERMISSION_DENIED");
        assertCode(admin.panelPost(PUNISHMENTS + "bulk-set-expiration", bulk), 403, "PERMISSION_DENIED");
    }

    @Test
    void theStaffFilterAnswersAListOfNames() throws Exception {
        var response = api.panelGet(PUNISHMENTS + "staff");

        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "names");
    }

    private static String punish(int typeOrdinal) throws Exception {
        var created = api.minecraftPost("/v1/minecraft/punishments/dynamic", Map.of(
            "targetUuid", TestDataProvider.getPlayers().getFirst().uuid(),
            "console", true,
            "issuerName", "TestBot",
            "type_ordinal", typeOrdinal,
            "reason", "Audit test punishment",
            "duration", ONE_DAY,
            "severity", "LOW",
            "status", "ACTIVE"));
        JsonHelper.assertStatus(created, 200);
        return JsonHelper.parseObject(created.body()).get("punishmentId").getAsString();
    }

    private static JsonObject punishment(String id) throws Exception {
        var response = api.panelGet("/v1/panel/players/punishments/" + id);
        JsonHelper.assertStatus(response, 200);
        return JsonHelper.parseObject(response.body());
    }

    private static JsonObject modification(JsonObject punishment, String type) {
        return objects(punishment.getAsJsonArray("modifications"))
            .filter(modification -> type.equals(modification.get("type").getAsString()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("The punishment has no " + type + " entry"));
    }

    private static Stream<String> loggedDescriptions() throws Exception {
        return objects(JsonHelper.parseArrayField(api.panelGet("/v1/panel/logs?limit=100").body(), "logs"))
            .map(entry -> entry.get("description").getAsString());
    }

    private static Stream<JsonObject> objects(Iterable<JsonElement> elements) {
        return StreamSupport.stream(elements.spliterator(), false).map(JsonElement::getAsJsonObject);
    }

    private static int affectedBy(HttpResponse<String> response) {
        JsonHelper.assertStatus(response, 200);
        return JsonHelper.parseObject(response.body()).get("count").getAsInt();
    }

    private static void assertCode(HttpResponse<String> response, int status, String code) {
        JsonHelper.assertStatus(response, status);
        assertEquals(code, JsonHelper.parseObject(response.body()).get("code").getAsString());
    }
}
