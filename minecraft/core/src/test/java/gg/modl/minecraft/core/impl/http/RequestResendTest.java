package gg.modl.minecraft.core.impl.http;

import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RequestResendTest {
    @Test
    void aWriteWhoseConnectionDropsBeforeTheAnswerIsSentOnlyOnce() throws Exception {
        try (ScriptedPanel panel = new ScriptedPanel()) {
            panel.answersAndCloses("").answersAndCloses(ScriptedPanel.response(200, ""));
            ModlHttpClientV3Impl client = new ModlHttpClientV3Impl(TestConnections.to(panel.origin(), "api-key"), false);
            try {
                ExecutionException failure = assertThrows(ExecutionException.class,
                        () -> client.updatePlayerServer("123e4567-e89b-12d3-a456-426614174000", "lobby")
                                .get(ScriptedPanel.WAIT_SECONDS, TimeUnit.SECONDS));

                assertInstanceOf(PanelUnavailableException.class, failure.getCause());
                assertEquals(1, panel.requests().size());
            } finally {
                client.shutdown();
            }
        }
    }
}
