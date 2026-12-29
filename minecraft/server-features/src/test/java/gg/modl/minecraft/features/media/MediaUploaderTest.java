package gg.modl.minecraft.features.media;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.VersionMismatchReports;
import gg.modl.minecraft.core.connection.BackendClientIdentity;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.media.MediaUploadGrant;
import gg.modl.minecraft.core.media.MediaUploadKind;
import gg.modl.minecraft.core.selfupdate.SelfUpdate;
import gg.modl.update.plugin.PluginServerRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MediaUploaderTest {
    private static final long TIMEOUT_SECONDS = 10;

    @TempDir
    Path directory;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(work -> {
        Thread thread = new Thread(work, "media-uploader-test");
        thread.setDaemon(true);
        thread.setUncaughtExceptionHandler((failed, error) -> { });
        return thread;
    });
    private HttpServer server;
    private MediaUploader<String> uploader;
    private File file;

    @BeforeEach
    void aBackendAcceptsUploads() throws IOException {
        file = Files.write(directory.resolve("clip.bin"), "clip".getBytes(StandardCharsets.UTF_8)).toFile();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", MediaUploaderTest::accept);
        server.start();
        BackendConnections connections = new BackendConnections(
                BackendEndpoint.of("http://127.0.0.1:" + server.getAddress().getPort(), "key"),
                BackendClientIdentity.newBoot(PlatformType.SPIGOT, PluginServerRole.CORE), new VersionMismatchReports(), SelfUpdate.NONE);
        uploader = MediaUploader.direct(connections, new ClipKind(), executor);
    }

    @AfterEach
    void stop() {
        server.stop(0);
        executor.shutdownNow();
    }

    @Test
    void anErrorDuringAnUploadFailsItAndFreesItsPlace() throws Exception {
        for (int attempt = 0; attempt < MediaUploader.MAX_PENDING_UPLOADS; attempt++) {
            NoClassDefFoundError missing = new NoClassDefFoundError("gg/modl/Missing");
            CompletableFuture<String> upload = uploader.upload(file, "clip", granted -> {
                throw missing;
            });

            ExecutionException failure = assertThrows(ExecutionException.class,
                    () -> upload.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            assertSame(missing, failure.getCause().getCause());
        }

        assertEquals("clip-1", uploader.upload(file, "clip").get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
    }

    private static void accept(HttpExchange exchange) throws IOException {
        exchange.getRequestBody().readAllBytes();
        exchange.sendResponseHeaders(200, -1);
        exchange.close();
    }

    private static final class ClipKind implements MediaUploadKind<String> {
        @Override
        public String label() {
            return "clip";
        }

        @Override
        public String initPath() {
            return "/clips";
        }

        @Override
        public String confirmPath(String mediaId) {
            return "/clips/" + mediaId + "/confirm";
        }

        @Override
        public String contentType() {
            return "text/plain";
        }

        @Override
        public byte[] encode(String request) {
            return request.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public MediaUploadGrant parseGrant(byte[] body) {
            return new MediaUploadGrant("clip-1", "/storage/clip-1", null, null);
        }
    }
}
