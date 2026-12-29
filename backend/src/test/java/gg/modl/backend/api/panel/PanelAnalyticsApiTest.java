package gg.modl.backend.api.panel;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class PanelAnalyticsApiTest {

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void getActivePunishmentsSortedAndFiltered() throws Exception {
        var response = api.panelGet("/v1/panel/audit/punishments?status=all&sort=duration&direction=asc&evidence=no");
        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "punishments");
    }

    @Test
    void getAuditPunishmentTypes() throws Exception {
        var response = api.panelGet("/v1/panel/audit/punishments/types");
        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "types");
    }

    @Test
    void getTicketAnalytics() throws Exception {
        var response = api.panelGet("/v1/panel/analytics/tickets?period=30d");
        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "byStatus");
    }

    @Test
    void getPunishmentAnalytics() throws Exception {
        var response = api.panelGet("/v1/panel/analytics/punishments?period=30d");
        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "byType");
    }

    @Test
    void getStaffPerformance() throws Exception {
        var response = api.panelGet("/v1/panel/audit/staff-performance?period=30d");
        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "staff");
    }

    @Test
    void getPlayerActivity() throws Exception {
        var response = api.panelGet("/v1/panel/analytics/player-activity?period=30d");
        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "newPlayersTrend");
    }
}

