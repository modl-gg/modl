package gg.modl.minecraft.core.boot;

import com.sun.net.httpserver.HttpServer;
import gg.modl.minecraft.core.connection.BackendEndpoint;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PanelHealthProbeTest {
    @Test
    void onlyAHealthyAnswerMeansThePanelRuns() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        AtomicInteger status = new AtomicInteger(200);
        server.createContext("/v1/health", exchange -> {
            exchange.sendResponseHeaders(status.get(), -1);
            exchange.close();
        });
        server.start();
        BackendEndpoint endpoint = BackendEndpoint.of("http://127.0.0.1:" + server.getAddress().getPort(), "key");

        assertTrue(new PanelHealthProbe().test(endpoint));
        status.set(503);
        assertFalse(new PanelHealthProbe().test(endpoint));
        status.set(200);
        server.stop(0);
        assertFalse(new PanelHealthProbe().test(endpoint));
    }
}
