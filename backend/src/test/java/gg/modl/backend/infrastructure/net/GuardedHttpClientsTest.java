package gg.modl.backend.infrastructure.net;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.HttpResponse;
import org.junit.jupiter.api.Test;

class GuardedHttpClientsTest {
    @Test
    void aRedirectIsAnAnswerAndIsNotFollowed() throws IOException {
        try (LoopbackHttpServer server = new LoopbackHttpServer(exchange -> {
            exchange.getResponseHeaders().set("Location", "/elsewhere");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        }); CloseableHttpClient client = LoopbackHttpServer.client()) {
            int status = client.execute(new HttpGet(server.url("/start")), HttpResponse::getCode);

            assertThat(status).isEqualTo(302);
            assertThat(server.requests()).isEqualTo(1);
        }
    }

    @Test
    void anUnavailableServerIsAskedOnlyOnce() throws IOException {
        try (LoopbackHttpServer server = new LoopbackHttpServer(exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "0");
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        }); CloseableHttpClient client = LoopbackHttpServer.client()) {
            int status = client.execute(new HttpGet(server.url("/")), HttpResponse::getCode);

            assertThat(status).isEqualTo(503);
            assertThat(server.requests()).isEqualTo(1);
        }
    }

    @Test
    void aClientWithoutCompressionAsksForNone() throws IOException {
        try (LoopbackHttpServer server = new LoopbackHttpServer(exchange -> {
            exchange.sendResponseHeaders(exchange.getRequestHeaders().containsKey("Accept-Encoding") ? 400 : 204, -1);
            exchange.close();
        }); CloseableHttpClient client = LoopbackHttpServer.client()) {
            int status = client.execute(new HttpGet(server.url("/")), HttpResponse::getCode);

            assertThat(status).isEqualTo(204);
        }
    }

    @Test
    void aPlainRequestDoesNotOfferAProtocolUpgrade() throws IOException {
        try (LoopbackHttpServer server = new LoopbackHttpServer(exchange -> {
            exchange.sendResponseHeaders(exchange.getRequestHeaders().containsKey("Upgrade") ? 400 : 204, -1);
            exchange.close();
        }); CloseableHttpClient client = LoopbackHttpServer.client()) {
            int status = client.execute(new HttpGet(server.url("/")), HttpResponse::getCode);

            assertThat(status).isEqualTo(204);
        }
    }
}
