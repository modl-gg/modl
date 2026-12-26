package gg.modl.backend.hostedimport.intake;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.junit.jupiter.api.Test;

class HttpArchiveTransportTest {
    private static final String ENDLESS_ARCHIVE = "HTTP/1.1 200 OK\r\nContent-Length: 100000000000\r\n\r\nstart";
    private static final Duration AT_ONCE = Duration.ofSeconds(10);

    @Test
    void closingAnUnfinishedArchiveEndsTheConnectionInsteadOfReadingTheRest() throws Exception {
        CountDownLatch connectionEnded = new CountDownLatch(1);
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
             HttpArchiveTransport transport = new HttpArchiveTransport(HttpClients.createDefault())) {
            Thread.ofVirtual().start(() -> answerAndWaitForTheEnd(server, connectionEnded));
            URI archive = new URI("http", null, server.getInetAddress().getHostAddress(), server.getLocalPort(), "/a.zip", null, null);
            InputStream body = transport.get(archive, 0, null).body();
            assertThat(body.readNBytes(5)).isEqualTo("start".getBytes(US_ASCII));

            assertTimeoutPreemptively(AT_ONCE, () -> closeLikeTheDownloader(body));

            assertThat(connectionEnded.await(AT_ONCE.toSeconds(), TimeUnit.SECONDS)).isTrue();
        }
    }

    private static void answerAndWaitForTheEnd(ServerSocket server, CountDownLatch connectionEnded) {
        try (Socket client = server.accept()) {
            client.getOutputStream().write(ENDLESS_ARCHIVE.getBytes(US_ASCII));
            client.getInputStream().transferTo(OutputStream.nullOutputStream());
            connectionEnded.countDown();
        } catch (IOException connectionReset) {
            connectionEnded.countDown();
        }
    }

    private static void closeLikeTheDownloader(InputStream body) {
        try {
            body.close();
        } catch (IOException connectionAlreadyClosed) {
            assertThat(connectionAlreadyClosed).isNotNull();
        }
    }
}
