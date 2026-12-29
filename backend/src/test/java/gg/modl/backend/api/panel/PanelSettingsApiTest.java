package gg.modl.backend.api.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelSettingsApiTest {
    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void getPunishmentTypes() throws Exception {
        var response = api.panelGet("/v1/panel/settings/punishment-types");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void punishmentDefaultsAreReadAndSavedBesideTheTypes() throws Exception {
        String path = "/v1/panel/settings/punishment-types/defaults";
        for (boolean silent : new boolean[] {true, false}) {
            var current = api.panelGet(path);
            JsonHelper.assertStatus(current, 200);
            long version = JsonHelper.parseObject(current.body()).getAsJsonObject("_meta").get("version").getAsLong();

            var saved = api.panelPatch(path, Map.of("expectedVersion", version, "settings", Map.of("silent", silent)));

            JsonHelper.assertStatus(saved, 200);
            assertEquals(silent, JsonHelper.parseObject(saved.body()).getAsJsonObject("data").get("silent").getAsBoolean());
        }
    }

    @Test
    void getGeneralSettings() throws Exception {
        var response = api.panelGet("/v1/panel/settings/general");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void getStatusThresholds() throws Exception {
        var response = api.panelGet("/v1/panel/settings/status-thresholds");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void checkApiKeyExists() throws Exception {
        var response = api.panelGet("/v1/panel/settings/api-keys/panel/exists");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void revealApiKey() throws Exception {
        var response = api.panelGet("/v1/panel/settings/api-keys/panel/reveal");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void generateApiKey() throws Exception {
        var response = api.panelPost("/v1/panel/settings/api-keys/panel/generate", Map.of());

        JsonHelper.assertStatus(response, 409);
        assertEquals("API_KEY_MANAGED_BY_CONFIG", JsonHelper.parseObject(response.body()).get("code").getAsString());
    }

    @Test
    void getAiModerationSettings() throws Exception {
        var response = api.panelGet("/v1/panel/settings/ai-moderation");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void getWebhookSettings() throws Exception {
        var response = api.panelGet("/v1/panel/settings/webhooks");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void getTicketForms() throws Exception {
        var response = api.panelGet("/v1/panel/settings/ticket-forms");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void getAiStatus() throws Exception {
        var response = api.panelGet("/v1/panel/settings/ai/status");
        JsonHelper.assertStatus(response, 200);
    }

    @Test
    void getQuickResponses() throws Exception {
        var response = api.panelGet("/v1/panel/settings/quick-responses");
        JsonHelper.assertStatus(response, 200);
    }
}
