package gg.modl.backend.infrastructure.net;

import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.util.Timeout;

final class LoopbackHttpServer implements AutoCloseable {
    private static final Timeout TIMEOUT = Timeout.ofSeconds(10);

    private final ExecutorService handlers = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicInteger requests = new AtomicInteger();
    private final HttpServer server;

    LoopbackHttpServer(HttpHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(handlers);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            handler.handle(exchange);
        });
        server.start();
    }

    static CloseableHttpClient client() {
        return GuardedHttpClients.create(
            new CheckedAddressResolver(host -> new InetAddress[] {InetAddress.getLoopbackAddress()}, (host, address) -> {
            }),
            new GuardedHttpClients.Limits(TIMEOUT, TIMEOUT, TIMEOUT, null, 1, 1, false));
    }

    String url(String path) {
        return "http://service.test:" + server.getAddress().getPort() + path;
    }

    int requests() {
        return requests.get();
    }

    @Override
    public void close() {
        server.stop(0);
        handlers.shutdownNow();
    }
}
