package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.rest.HealthController;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.apache.catalina.Context;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PublicPortTest {
    private static final String HEALTH = "/v1/health";
    private static final long WAIT_SECONDS = 20;

    @TempDir
    Path baseDirectory;

    private final PublicPort publicPort = new PublicPort();
    private final CappedHttpProtocol protocol = new CappedHttpProtocol();
    private final Connector publicConnector = new Connector(protocol);
    private final Connector pluginConnector = new Connector(new LocalPluginProtocol());
    private final Tomcat tomcat = new Tomcat();
    private final HttpClient http = HttpClient.newHttpClient();
    private final CompletableFuture<Void> earlierPanel = new CompletableFuture<>();
    private volatile boolean acceptorRunsOut;
    private volatile boolean pollerRunsOut;

    @BeforeEach
    void start() throws Exception {
        ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
        protocol.setExecutor(task -> {
            if (pollerRunsOut) {
                throw new OutOfMemoryError("poller");
            }
            workers.execute(task);
        });
        protocol.letIn(new PluginNetworks() {
            @Override
            boolean contains(String address) {
                if (acceptorRunsOut) {
                    throw new OutOfMemoryError("acceptor");
                }
                return super.contains(address);
            }
        });
        publicPort.servedBy(protocol);
        assertThat(publicPort.isServing()).isTrue();
        tomcat.setBaseDir(baseDirectory.toString());
        publicConnector.setPort(0);
        tomcat.setConnector(publicConnector);
        pluginConnector.setPort(0);
        tomcat.getService().addConnector(pluginConnector);
        Context context = tomcat.addContext("", baseDirectory.toString());
        Tomcat.addServlet(context, "health", new HealthServlet(new HealthController(Clock.systemUTC(), publicPort)));
        context.addServletMapping(HEALTH, "health");
        Thread.ofPlatform().daemon().name(protocol.getName().replace("\"", "") + "-Acceptor").start(earlierPanel::join);
        tomcat.start();
    }

    @AfterEach
    void stop() throws Exception {
        tomcat.stop();
        assertThat(publicPort.isServing()).isTrue();
        tomcat.destroy();
        earlierPanel.complete(null);
    }

    @Test
    void theHealthAnswerNoticesAnAcceptorThatDied() throws Exception {
        assertThat(health(publicConnector)).isEqualTo(200);
        assertThat(health(pluginConnector)).isEqualTo(200);

        acceptorRunsOut = true;

        awaitFailureAfterOneConnection();
    }

    @Test
    void theHealthAnswerNoticesAPollerThatDied() throws Exception {
        assertThat(health(publicConnector)).isEqualTo(200);
        assertThat(health(pluginConnector)).isEqualTo(200);

        pollerRunsOut = true;

        awaitFailureAfterOneConnection();
    }

    @Test
    void aPausedPortIsNotDead() throws Exception {
        publicConnector.pause();

        assertThat(health(pluginConnector)).isEqualTo(200);

        publicConnector.resume();
        assertThat(health(publicConnector)).isEqualTo(200);
    }

    @Test
    void aThreadLeftByAnEarlierPanelDoesNotCount() throws Exception {
        assertThat(health(pluginConnector)).isEqualTo(200);

        earlierPanel.complete(null);

        assertThat(health(pluginConnector)).isEqualTo(200);
    }

    private void awaitFailureAfterOneConnection() throws Exception {
        try (Socket visitor = new Socket(InetAddress.getLoopbackAddress(), publicConnector.getLocalPort())) {
            visitor.getOutputStream().write(("GET " + HEALTH + " HTTP/1.1\r\nHost: modl\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
            while (health(pluginConnector) == 200 && System.nanoTime() < deadline) {
                TimeUnit.MILLISECONDS.sleep(20);
            }
        }
        assertThat(health(pluginConnector)).isEqualTo(503);
    }

    private int health(Connector connector) throws Exception {
        URI uri = URI.create("http://127.0.0.1:" + connector.getLocalPort() + HEALTH);
        return http.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static final class HealthServlet extends HttpServlet {
        private static final long serialVersionUID = 1L;

        private final transient HealthController health;

        private HealthServlet(HealthController health) {
            this.health = health;
        }

        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response) {
            response.setStatus(health.health().getStatusCode().value());
        }
    }
}
