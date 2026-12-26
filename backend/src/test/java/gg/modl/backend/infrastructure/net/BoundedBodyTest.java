package gg.modl.backend.infrastructure.net;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.junit.jupiter.api.Test;

class BoundedBodyTest {
    private static final int LIMIT = 20_000;

    @Test
    void aBodyAtTheLimitIsReadWhole() throws IOException {
        byte[] body = "x".repeat(LIMIT).getBytes(StandardCharsets.UTF_8);

        assertThat(read(answering(body))).isEqualTo(body);
    }

    @Test
    void oneByteMoreThanTheLimitIsRefused() {
        assertThatThrownBy(() -> read(answering(new byte[LIMIT + 1]))).isInstanceOf(BoundedBody.TooLargeException.class)
            .hasMessage("The response is larger than 20000 bytes");
    }

    @Test
    void anAnswerWithoutABodyIsEmpty() throws IOException {
        assertThat(read(exchange -> {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        })).isEmpty();
    }

    private static byte[] read(HttpHandler handler) throws IOException {
        try (LoopbackHttpServer server = new LoopbackHttpServer(handler); CloseableHttpClient client = LoopbackHttpServer.client()) {
            HttpGet request = new HttpGet(server.url("/"));
            return client.execute(request, response -> BoundedBody.read(request, response.getEntity(), LIMIT));
        }
    }

    private static HttpHandler answering(byte[] body) {
        return exchange -> {
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write(body);
            exchange.close();
        };
    }
}
