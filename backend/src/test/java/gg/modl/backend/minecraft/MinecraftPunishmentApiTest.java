package gg.modl.backend.minecraft;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.settings.data.DefaultPunishmentTypes;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.JsonLists;
import gg.modl.backend.support.TestDataProvider.PlayerInfo;
import gg.modl.backend.support.TestDataProvider;
import gg.modl.backend.support.TestPunishment;
import gg.modl.proto.modl.v1.PlayerLoginRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class MinecraftPunishmentApiTest {
    private static final String PUNISHMENTS = "/v1/minecraft/punishments";
    private static final int CHAT_ABUSE = 6;

    static ApiClient api;

    private static PlayerInfo player;
    private static int typeOrdinal;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
        player = TestDataProvider.getPlayers().getFirst();
        typeOrdinal = TestDataProvider.getPunishmentTypeForOfflinePlayers().ordinal();
    }

    @Test
    void aPunishmentIsStoredWithItsIssuerAndPardonedOnce() throws Exception {
        try (TestPunishment punishment = punish(player, typeOrdinal)) {
            JsonObject created = stored(punishment);
            assertEquals("Console", created.get("issuerName").getAsString());
            assertEquals(typeOrdinal, created.get("typeOrdinal").getAsInt());
            assertEquals(player.uuid(), created.get("playerUuid").getAsString());

            Map<String, Object> pardon = Map.of("console", true, "issuerName", "TestBot", "reason", "Backend test");
            assertTrue(change(punishment, "pardon", pardon).get("success").getAsBoolean());
            assertFalse(change(punishment, "pardon", pardon).get("success").getAsBoolean());

            assertThat(JsonLists.texts(JsonLists.objects(stored(punishment), "modifications"), "type"))
                .containsExactly("MANUAL_PARDON");
        }
    }

    @Test
    void theLegacyCreateRouteStoresThePunishmentAndAnswersNothing() throws Exception {
        String reason = "Backend test " + UUID.randomUUID();

        var response = api.minecraftPost(PUNISHMENTS + "/create", Map.of(
            "targetUuid", player.uuid(),
            "console", true,
            "issuerName", "TestBot",
            "type_ordinal", typeOrdinal,
            "reason", reason,
            "duration", 60));

        JsonHelper.assertStatus(response, 200);
        assertThat(response.body()).isEmpty();
        JsonObject created = JsonLists.listed(api.minecraftGet(PUNISHMENTS + "/recent?hours=48"), "punishments").stream()
            .filter(listed -> JsonLists.texts(List.of(listed.getAsJsonObject("data")), "reason").contains(reason))
            .findFirst().orElseThrow();
        assertEquals("Console", created.get("issuerName").getAsString());
        assertEquals(player.uuid(), created.get("playerUuid").getAsString());
        JsonHelper.assertStatus(api.minecraftPost(PUNISHMENTS + "/" + created.get("id").getAsString() + "/pardon",
            Map.of("console", true, "issuerName", "TestBot", "reason", "Backend test cleanup")), 200);
    }

    @Test
    void anUploadTokenIsIssuedForAPunishment() throws Exception {
        try (TestPunishment punishment = punish(player, typeOrdinal)) {
            assertThat(change(punishment, "upload-token", Map.of("console", true, "issuerName", "TestBot"))
                .get("token").getAsString()).isNotBlank();
        }
    }

    @Test
    void theRecentListContainsANewPunishment() throws Exception {
        try (TestPunishment punishment = punish(player, typeOrdinal)) {
            assertThat(JsonLists.texts(
                JsonLists.listed(api.minecraftGet(PUNISHMENTS + "/recent?hours=48"), "punishments"), "id"))
                .contains(punishment.id());
        }
    }

    @Test
    void thePreviewNamesThePointsOfEverySeverity() throws Exception {
        var response = api.minecraftGet(
            PUNISHMENTS + "/preview?playerUuid=" + player.uuid() + "&typeOrdinal=" + CHAT_ABUSE);

        JsonHelper.assertStatus(response, 200);
        JsonObject preview = JsonHelper.parseObject(response.body());
        assertTrue(preview.get("success").getAsBoolean());
        assertEquals(1, preview.getAsJsonObject("lenient").get("points").getAsInt());
        assertEquals(1, preview.getAsJsonObject("regular").get("points").getAsInt());
        assertEquals(2, preview.getAsJsonObject("aggravated").get("points").getAsInt());
        assertThat(preview.getAsJsonObject("aggravated").get("durationMs").getAsLong())
            .isGreaterThan(preview.getAsJsonObject("lenient").get("durationMs").getAsLong());
    }

    @Test
    void anAcknowledgedPunishmentHasStarted() throws Exception {
        try (TestPunishment punishment = punish(player, typeOrdinal)) {
            assertFalse(hasStarted(stored(punishment)));

            JsonHelper.assertStatus(api.minecraftPost(PUNISHMENTS + "/acknowledge", Map.of(
                "punishmentId", punishment.id(),
                "playerUuid", player.uuid(),
                "success", true)), 200);

            assertTrue(hasStarted(stored(punishment)));
        }
    }

    @Test
    void aNoteIsAddedToThePunishment() throws Exception {
        try (TestPunishment punishment = punish(player, typeOrdinal)) {
            assertTrue(change(punishment, "note",
                Map.of("console", true, "issuerName", "TestBot", "note", "API test note")).get("success").getAsBoolean());

            assertThat(JsonLists.texts(JsonLists.objects(stored(punishment), "notes"), "text")).contains("API test note");
        }
    }

    @Test
    void evidenceIsAddedToThePunishment() throws Exception {
        String url = "https://example.com/evidence.png";
        try (TestPunishment punishment = punish(player, typeOrdinal)) {
            assertTrue(change(punishment, "evidence",
                Map.of("console", true, "issuerName", "TestBot", "evidenceUrl", url)).get("success").getAsBoolean());

            assertThat(JsonLists.texts(JsonLists.objects(stored(punishment), "evidence"), "url")).containsExactly(url);
        }
    }

    @Test
    void aDurationChangeIsRecorded() throws Exception {
        try (TestPunishment punishment = punish(player, typeOrdinal)) {
            assertTrue(change(punishment, "duration",
                Map.of("console", true, "issuerName", "TestBot", "newDuration", 120)).get("success").getAsBoolean());

            JsonObject recorded = JsonLists.objects(stored(punishment), "modifications").getFirst();
            assertEquals("MANUAL_DURATION_CHANGE", recorded.get("type").getAsString());
            assertEquals(120L, recorded.get("effectiveDuration").getAsLong());
        }
    }

    @Test
    void aToggledOptionIsStored() throws Exception {
        try (TestPunishment punishment = punish(player, DefaultPunishmentTypes.MANUAL_BAN_ORDINAL)) {
            assertTrue(change(punishment, "toggle", Map.of(
                "console", true, "issuerName", "TestBot", "option", "ALT_BLOCKING", "enabled", true))
                .get("success").getAsBoolean());

            assertTrue(stored(punishment).getAsJsonObject("data").get("altBlocking").getAsBoolean());
        }
    }

    @Test
    void everyTypeCanBeIssuedFromTheGame() throws Exception {
        bringOnline(player);
        for (var type : TestDataProvider.getPunishmentTypes()) {
            if (type.ordinal() != Punishment.LINKED_BAN_TYPE_ORDINAL) {
                try (TestPunishment punishment = punish(player, type.ordinal())) {
                    assertEquals(type.ordinal(), stored(punishment).get("typeOrdinal").getAsInt(), type.name());
                }
            }
        }
    }

    @Test
    void everyKnownPlayerCanBePunished() throws Exception {
        for (PlayerInfo target : TestDataProvider.getPlayers()) {
            try (TestPunishment punishment = punish(target, typeOrdinal)) {
                assertEquals(target.uuid(), stored(punishment).get("playerUuid").getAsString());
            }
        }
    }

    private static void bringOnline(PlayerInfo target) throws Exception {
        assertEquals(200, api.minecraftPostProto("/v3/minecraft/players/join", PlayerLoginRequest.newBuilder()
            .setMinecraftUuid(target.uuid())
            .setUsername(target.username())
            .setIpAddress("127.0.0.1")
            .setServerName("lobby")
            .build()).statusCode());
    }

    private static TestPunishment punish(PlayerInfo target, int typeOrdinal) throws Exception {
        return TestPunishment.create(api, UUID.fromString(target.uuid()), typeOrdinal);
    }

    private static JsonObject stored(TestPunishment punishment) throws Exception {
        var response = api.minecraftGet(PUNISHMENTS + "/" + punishment.id());
        JsonHelper.assertStatus(response, 200);
        return JsonHelper.parseObject(response.body()).getAsJsonObject("punishment");
    }

    private static JsonObject change(TestPunishment punishment, String route, Map<String, Object> body) throws Exception {
        var response = api.minecraftPost(PUNISHMENTS + "/" + punishment.id() + "/" + route, body);
        JsonHelper.assertStatus(response, 200);
        return JsonHelper.parseObject(response.body());
    }

    private static boolean hasStarted(JsonObject punishment) {
        return punishment.has("started") && !punishment.get("started").isJsonNull();
    }
}
