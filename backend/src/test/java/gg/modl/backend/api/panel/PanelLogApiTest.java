package gg.modl.backend.api.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    @Test
    void beforeReturnsOnlyOlderEntries() throws Exception {
        for (int change = 1; change <= 2; change++) {
            JsonHelper.assertSuccess(api.panelPost("/v1/panel/staff/invite",
                Map.of("email", "logged-" + change + "@example.com", "role", "Helper")));
        }
        List<Long> newest = ids(api.panelGet("/v1/panel/logs?limit=2"));

        List<Long> older = ids(api.panelGet("/v1/panel/logs?limit=100&before=" + newest.getFirst()));

        assertEquals(newest.get(1), older.getFirst());
        assertTrue(older.stream().allMatch(id -> id < newest.getFirst()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "x"})
    void beforeMustBeAnEntryId(String before) throws Exception {
        JsonHelper.assertStatus(api.panelGet("/v1/panel/logs?before=" + before), 400);
    }

    private static List<Long> ids(HttpResponse<String> response) {
        JsonHelper.assertStatus(response, 200);
        return StreamSupport.stream(JsonHelper.parseArrayField(response.body(), "logs").spliterator(), false)
            .map(entry -> entry.getAsJsonObject().get("id").getAsLong())
            .toList();
    }
}
