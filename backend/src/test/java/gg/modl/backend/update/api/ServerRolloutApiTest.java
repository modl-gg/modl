package gg.modl.backend.update.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@HttpIntegrationTest
class ServerRolloutApiTest {
    private final ApiClient api = new ApiClient();

    @ParameterizedTest
    @ValueSource(strings = {"cancel", "continue"})
    void aRolloutThatIsNotRunningCannotBeChanged(String action) throws Exception {
        HttpResponse<String> response = api.panelPost("/v1/panel/updates/rollout/" + action, Map.of());

        JsonHelper.assertStatus(response, 409);
        assertEquals("UPDATE_ROLLOUT_NOT_RUNNING", JsonHelper.parseObject(response.body()).get("code").getAsString());
    }

    @Test
    void tryAgainWorksWithoutARollout() throws Exception {
        HttpResponse<String> response = api.panelPost("/v1/panel/updates/rollout/retry", Map.of());

        JsonHelper.assertStatus(response, 200);
        JsonHelper.assertJsonHas(response, "servers");
    }

    @Test
    void everyMinecraftAnswerNamesTheTargetOnce() throws Exception {
        HttpResponse<String> response = api.minecraftGet("/v1/minecraft/punishments/types");

        JsonHelper.assertStatus(response, 200);
        assertEquals(1, response.headers().allValues("X-Modl-Plugin-Target").size());
    }
}
