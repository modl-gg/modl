package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.http.request.ChatLogBatchRequest;
import gg.modl.minecraft.api.http.request.CommandLogBatchRequest;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(30)
class LogUploadServiceTest {
    private static final long DRAIN_TIMEOUT_MILLIS = 100;

    private final ChatCommandLogService logs = new ChatCommandLogService();
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final List<ChatLogBatchRequest> chatUploads = new CopyOnWriteArrayList<>();
    private final List<CommandLogBatchRequest> commandUploads = new CopyOnWriteArrayList<>();
    private CompletableFuture<Void> answer = CompletableFuture.completedFuture(null);
    private final LogUploadService uploads = new LogUploadService(TestHttpClients.connected(new FakeModlHttpClient() {
        @Override
        public CompletableFuture<Void> submitChatLogs(ChatLogBatchRequest request) {
            chatUploads.add(request);
            return answer;
        }

        @Override
        public CompletableFuture<Void> submitCommandLogs(CommandLogBatchRequest request) {
            commandUploads.add(request);
            return answer;
        }
    }), logs, logger, false, DRAIN_TIMEOUT_MILLIS);

    @Test
    void stoppingUploadsWhatIsStillBuffered() {
        uploads.start();
        bufferOneOfEach();

        uploads.stop();

        assertEquals(1, chatUploads.size());
        assertEquals("hello", chatUploads.get(0).getEntries().get(0).getMessage());
        assertEquals(1, commandUploads.size());
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void stoppingReturnsWhenAnUploadHangs() {
        answer = new CompletableFuture<>();
        uploads.start();
        bufferOneOfEach();

        uploads.stop();

        assertEquals(1, logger.warnings().size());
        assertTrue(logger.warnings().get(0).startsWith("Timed out draining buffered logs"));
    }

    @Test
    void aSecondStopDoesNothing() {
        uploads.start();
        uploads.stop();
        bufferOneOfEach();

        uploads.stop();

        assertTrue(chatUploads.isEmpty());
        assertTrue(commandUploads.isEmpty());
    }

    private void bufferOneOfEach() {
        String player = UUID.randomUUID().toString();
        logs.addChatMessage(player, "Notch", "hello", "survival");
        logs.addCommand(player, "Notch", "/spawn", "survival");
    }
}
