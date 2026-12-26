package gg.modl.minecraft.core.impl.http;

import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ListQueryTest {
    private static final UUID PLAYER = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    private ScriptedPanel panel;
    private ModlHttpClientV3Impl client;

    @BeforeEach
    void startPanel() throws IOException {
        panel = new ScriptedPanel().answers(ScriptedPanel.response(200, ""));
        client = new ModlHttpClientV3Impl(TestConnections.to(panel.origin(), "api-key"), false);
    }

    @AfterEach
    void stopPanel() throws IOException {
        client.shutdown();
        panel.close();
    }

    @Test
    void reportsNameTheirLimitAndLeaveOutATypeThatIsNotSet() throws Exception {
        assertRequested("/v3/minecraft/reports?limit=100&status=open", client.getReports("open", null, 100));
    }

    @Test
    void aPlayersReportsNameTheirTypeWhenItIsSet() throws Exception {
        assertRequested("/v3/minecraft/reports/player/" + PLAYER + "?limit=20&status=all&type=chat",
                client.getPlayerReports(PLAYER, "all", "chat", 20));
    }

    @Test
    void ticketsWithoutAFilterNameOnlyTheirLimit() throws Exception {
        assertRequested("/v3/minecraft/tickets?limit=50", client.getTickets(null, null, 50));
    }

    private void assertRequested(String path, CompletableFuture<?> request) throws Exception {
        request.get(ScriptedPanel.WAIT_SECONDS, TimeUnit.SECONDS);
        assertEquals(Collections.singletonList("GET " + path + " HTTP/1.1"), panel.requests());
    }
}
