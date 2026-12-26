package gg.modl.backend.infrastructure.net;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.time.Duration;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class RequestDeadlineTest {
    private static final int LIMIT = 1_000_000;

    @Test
    void anAnswerThatTricklesInEndsAtTheDeadline() throws IOException {
        try (LoopbackHttpServer server = new LoopbackHttpServer(RequestDeadlineTest::trickle);
             CloseableHttpClient client = LoopbackHttpServer.client()) {
            HttpGet request = new HttpGet(server.url("/"));
            try (RequestDeadline deadline = RequestDeadline.start(request, Duration.ofMillis(400))) {
                assertThatThrownBy(() -> client.execute(request,
                    response -> BoundedBody.read(request, response.getEntity(), LIMIT))).isInstanceOf(IOException.class);

                assertThat(deadline.passed()).isTrue();
                assertThat(deadline.remaining()).isZero();
            }
        }
    }

    @Test
    void aRequestThatEndsInTimeIsNeverAborted() throws InterruptedException {
        HttpGet request = new HttpGet("http://service.test/");
        RequestDeadline deadline = RequestDeadline.start(request, Duration.ofMillis(150));
        assertThat(deadline.remaining()).isPositive().isLessThanOrEqualTo(Duration.ofMillis(150));

        deadline.close();
        Thread.sleep(300);

        assertThat(deadline.passed()).isFalse();
        assertThat(request.isAborted()).isFalse();
    }

    private static void trickle(HttpExchange exchange) throws IOException {
        exchange.sendResponseHeaders(200, 0);
        try {
            while (!Thread.currentThread().isInterrupted()) {
                exchange.getResponseBody().write('x');
                exchange.getResponseBody().flush();
                Thread.sleep(50);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } finally {
            exchange.close();
        }
    }
}
