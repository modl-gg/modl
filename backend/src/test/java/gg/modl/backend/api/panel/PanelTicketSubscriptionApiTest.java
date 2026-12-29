package gg.modl.backend.api.panel;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelTicketSubscriptionApiTest {

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void getAssignedUpdates() throws Exception {
        var response = api.panelGet("/v1/panel/ticket-subscriptions/assigned-updates?limit=5");
        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "updates");
    }
}
