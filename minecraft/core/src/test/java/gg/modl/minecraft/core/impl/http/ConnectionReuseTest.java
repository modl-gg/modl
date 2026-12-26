package gg.modl.minecraft.core.impl.http;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectionReuseTest {
    private static final String PLAYER = "123e4567-e89b-12d3-a456-426614174000";

    private ScriptedPanel panel;
    private ModlHttpClientV3Impl client;

    @BeforeEach
    void startPanel() throws IOException {
        panel = new ScriptedPanel();
        client = new ModlHttpClientV3Impl(TestConnections.to(panel.origin(), "api-key"), false);
    }

    @AfterEach
    void stopPanel() throws IOException {
        client.shutdown();
        panel.close();
    }

    @Test
    void consecutiveRequestsShareOneConnection() throws Exception {
        panel.answers(ScriptedPanel.response(200, "")).answers(ScriptedPanel.response(200, ""));

        reportServer("lobby");
        reportServer("survival");

        assertEquals(2, panel.requests().size());
        assertEquals(1, panel.connections());
    }

    @Test
    void anErrorAnswerKeepsTheConnection() throws Exception {
        panel.answers(ScriptedPanel.response(404, "{}")).answers(ScriptedPanel.response(200, ""));

        ExecutionException refused = assertThrows(ExecutionException.class, () -> reportServer("lobby"));
        reportServer("survival");

        assertInstanceOf(ApiClientException.class, refused.getCause());
        assertEquals(1, panel.connections());
    }

    @Test
    void aConnectionThePanelClosedWhileIdleIsReplaced() throws Exception {
        panel.answersAndCloses(ScriptedPanel.response(200, "")).answers(ScriptedPanel.response(200, ""));

        reportServer("lobby");
        assertTrue(panel.awaitClosedConnection());
        reportServer("survival");

        assertEquals(2, panel.requests().size());
        assertEquals(2, panel.connections());
    }

    private void reportServer(String server) throws Exception {
        client.updatePlayerServer(PLAYER, server).get(ScriptedPanel.WAIT_SECONDS, TimeUnit.SECONDS);
    }
}
