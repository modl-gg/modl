package gg.modl.backend.api.panel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.ControllerRoutes;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.JsonLists;
import gg.modl.backend.support.TestDataProvider;
import gg.modl.backend.support.TestDataProvider.PlayerInfo;
import gg.modl.backend.support.TestPunishment;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelPlayerApiTest {
    private static final String PLAYERS = "/v1/panel/players";

    static ApiClient api;

    private static String testUuid;
    private static String testUsername;
    private static int testTypeOrdinal;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();

        PlayerInfo player = TestDataProvider.getPlayers().getFirst();
        testUuid = player.uuid();
        testUsername = player.username();
        testTypeOrdinal = TestDataProvider.getPunishmentTypeForOfflinePlayers().ordinal();
    }

    @Test
    void searchPlayers() throws Exception {
        var response = api.panelGet(PLAYERS + "?search=" + testUsername);

        assertThat(JsonLists.texts(JsonLists.listed(response, "items"), "uuid")).contains(testUuid);
    }

    @Test
    void getPlayerByUuid() throws Exception {
        assertEquals(testUuid, player().get("minecraftUuid").getAsString());
    }

    @Test
    void playerWriteRoutesOutsideLoginsAndImportsDoNotExist() throws Exception {
        assertThat(ControllerRoutes.linesUnder(PLAYERS))
            .contains("GET " + PLAYERS)
            .doesNotContain("POST " + PLAYERS, "POST " + PLAYERS + "/{uuid}/usernames", "POST " + PLAYERS + "/{uuid}/ips",
                "GET " + PLAYERS + "/{uuid}/punishments/active");
    }

    @Test
    void addNote() throws Exception {
        JsonHelper.assertStatus(api.panelPost(PLAYERS + "/" + testUuid + "/notes", Map.of("text", "Panel API test note")), 200);

        assertThat(JsonLists.texts(JsonLists.objects(player(), "notes"), "text")).contains("Panel API test note");
    }

    @Test
    void searchPunishments() throws Exception {
        try (TestPunishment punishment = punish()) {
            var response = api.panelGet(PLAYERS + "/punishments/search?q=" + punishment.id() + "&activeOnly=false");

            assertThat(JsonLists.texts(JsonLists.listed(response, "results"), "id")).containsExactly(punishment.id());
        }
    }

    @Test
    void getLinkedAccounts() throws Exception {
        assertThat(JsonLists.texts(JsonLists.listed(api.panelGet(PLAYERS + "/" + testUuid + "/linked"), "linkedAccounts"), "minecraftUuid"))
            .doesNotContain(testUuid);
    }

    @Test
    void findLinked() throws Exception {
        JsonHelper.assertStatus(api.panelPost(PLAYERS + "/" + testUuid + "/find-linked", Map.of()), 200);
    }

    @Test
    void createPunishmentFromPanel() throws Exception {
        String reason = "Panel API test " + UUID.randomUUID();

        JsonHelper.assertStatus(api.panelPost(PLAYERS + "/" + testUuid + "/punishments", Map.of(
            "typeOrdinal", testTypeOrdinal,
            "reason", reason,
            "duration", 60,
            "severity", "LOW")), 200);

        JsonObject created = JsonLists.named(JsonLists.objects(player(), "punishments"), "reason", reason);
        assertEquals(testTypeOrdinal, created.get("typeOrdinal").getAsInt());
        JsonHelper.assertStatus(api.panelPost("/v1/panel/audit/punishments/" + created.get("id").getAsString() + "/rollback",
            Map.of("reason", "test cleanup")), 200);
    }

    @Test
    void addPunishmentNote() throws Exception {
        try (TestPunishment punishment = punish()) {
            JsonHelper.assertStatus(api.panelPost(PLAYERS + "/" + testUuid + "/punishments/" + punishment.id() + "/notes",
                Map.of("text", "Panel test note")), 200);

            assertThat(JsonLists.texts(JsonLists.objects(punishment(punishment.id()), "notes"), "text")).contains("Panel test note");
        }
    }

    @Test
    void getPunishmentById() throws Exception {
        try (TestPunishment punishment = punish()) {
            assertEquals(punishment.id(), punishment(punishment.id()).get("id").getAsString());
        }
    }

    @Test
    void addEvidence() throws Exception {
        String url = "https://example.com/evidence.png";
        try (TestPunishment punishment = punish()) {
            JsonHelper.assertStatus(api.panelPost(PLAYERS + "/" + testUuid + "/punishments/" + punishment.id() + "/evidence",
                Map.of("url", url, "type", "LINK")), 200);

            assertThat(JsonLists.texts(JsonLists.objects(punishment(punishment.id()), "evidence"), "url")).containsExactly(url);
        }
    }

    @Test
    void getLinkedBans() throws Exception {
        try (TestPunishment punishment = punish()) {
            assertThat(JsonLists.listed(api.panelGet(PLAYERS + "/punishments/" + punishment.id() + "/linked-bans"), "linkedBans"))
                .isEmpty();
        }
    }

    private static TestPunishment punish() throws Exception {
        return TestPunishment.create(api, UUID.fromString(testUuid), testTypeOrdinal);
    }

    private static JsonObject player() throws Exception {
        var response = api.panelGet(PLAYERS + "/" + testUuid);
        JsonHelper.assertStatus(response, 200);
        return JsonHelper.parseObject(response.body());
    }

    private static JsonObject punishment(String id) throws Exception {
        var response = api.panelGet(PLAYERS + "/punishments/" + id);
        JsonHelper.assertStatus(response, 200);
        return JsonHelper.parseObject(response.body());
    }
}
