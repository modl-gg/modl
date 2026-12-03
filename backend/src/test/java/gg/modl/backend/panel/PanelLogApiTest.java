package gg.modl.backend.panel;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelLogApiTest {

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void getLogs() throws Exception {
        var response = api.panelGet("/v1/panel/logs?limit=10");
        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "logs");
    }
}

