package gg.modl.minecraft.features.reporter;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackendTicketCreatorTest {
    private final RecordingLogger logger = new RecordingLogger();

    @Test
    void aCreatedTicketCompletesTheFuture() {
        CompletableFuture<Void> filed = file(answering(CompletableFuture.completedFuture(
                new CreateTicketResponse("123456", null, true, null))));

        assertTrue(filed.isDone());
        assertFalse(filed.isCompletedExceptionally());
        assertEquals(Collections.singletonList("[anticheat] Report ticket created: 123456"), logger.infos);
        assertTrue(logger.warnings.isEmpty());
    }

    @Test
    void aRefusedTicketFailsWithOneWarning() {
        CompletableFuture<Void> filed = file(answering(CompletableFuture.completedFuture(
                new CreateTicketResponse(null, "Tickets are closed", false, null))));

        assertFailedWith(filed, "[anticheat] Failed to create report ticket: Tickets are closed");
    }

    @Test
    void aFailedRequestFailsWithOneWarning() {
        CompletableFuture<CreateTicketResponse> request = new CompletableFuture<>();
        CompletableFuture<Void> filed = file(answering(request));
        assertFalse(filed.isDone());

        request.completeExceptionally(new IOException("connect timed out"));

        assertFailedWith(filed, "[anticheat] Error creating report ticket: connect timed out");
    }

    @Test
    void aClientThatIsNotConnectedFailsWithOneWarning() {
        CompletableFuture<Void> filed = file(() -> {
            throw new IllegalStateException("not connected");
        });

        assertFailedWith(filed, "[anticheat] Error creating report ticket: not connected");
    }

    private CompletableFuture<Void> file(Supplier<ModlHttpClient> client) {
        return BackendTicketCreator.standalone(logger, client).createTicket(TicketRequest.builder()
                .automatedSource("TestAC")
                .type("player")
                .subject("subject")
                .description("description")
                .reportedPlayerUuid("0f8fad5b-d9cb-469f-a165-70867728950e")
                .reportedPlayerName("byteful")
                .priority("NORMAL")
                .createdServer("lobby")
                .build());
    }

    private void assertFailedWith(CompletableFuture<Void> filed, String warning) {
        assertTrue(filed.isCompletedExceptionally());
        assertEquals(Collections.singletonList(warning), logger.warnings);
        assertEquals(0, logger.stackTraces);
        assertTrue(logger.infos.isEmpty());
    }

    private static Supplier<ModlHttpClient> answering(CompletableFuture<CreateTicketResponse> answer) {
        ModlHttpClient client = (ModlHttpClient) Proxy.newProxyInstance(ModlHttpClient.class.getClassLoader(),
                new Class<?>[]{ModlHttpClient.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("createTicket")) return answer;
                    throw new UnsupportedOperationException(method.getName());
                });
        return () -> client;
    }

    private static final class RecordingLogger implements PluginLogger {
        private final List<String> infos = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private int stackTraces;

        @Override
        public void info(String message) {
            infos.add(message);
        }

        @Override
        public void warning(String message) {
            warnings.add(message);
        }

        @Override
        public void warning(String message, Throwable throwable) {
            stackTraces++;
        }

        @Override
        public void severe(String message) {
            warnings.add(message);
        }
    }
}
