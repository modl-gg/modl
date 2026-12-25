package gg.modl.backend.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ApiClientRateLimitTest {
    private static final String PATH = "/limited";
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int OK = 200;

    private final List<Duration> waits = new ArrayList<>();
    private final AtomicInteger requests = new AtomicInteger();
    private HttpServer server;
    private int refusals;
    private @Nullable String retryAfter = "3";

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext(PATH, exchange -> {
            boolean refused = requests.incrementAndGet() <= refusals;
            if (refused && retryAfter != null) {
                exchange.getResponseHeaders().set("Retry-After", retryAfter);
            }
            exchange.sendResponseHeaders(refused ? TOO_MANY_REQUESTS : OK, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void aRefusedRequestWaitsAsLongAsTheServerAsksAndIsSentAgain() throws Exception {
        refusals = 2;

        assertThat(client().rawGet(PATH).statusCode()).isEqualTo(OK);
        assertThat(waits).containsExactly(Duration.ofSeconds(3), Duration.ofSeconds(3));
        assertThat(requests).hasValue(3);
    }

    @Test
    void aRequestThatStaysRefusedReturnsTheRefusal() throws Exception {
        refusals = Integer.MAX_VALUE;

        assertThat(client().rawGet(PATH).statusCode()).isEqualTo(TOO_MANY_REQUESTS);
        assertThat(waits).hasSize(ApiClient.RATE_LIMIT_RETRIES);
        assertThat(requests).hasValue(ApiClient.RATE_LIMIT_RETRIES + 1);
    }

    @Test
    void aRefusalThatOutlastsTheBudgetIsReturnedWithoutAWait() throws Exception {
        refusals = 1;
        retryAfter = "1200";

        assertThat(client().rawGet(PATH).statusCode()).isEqualTo(TOO_MANY_REQUESTS);
        assertThat(waits).isEmpty();
        assertThat(requests).hasValue(1);
    }

    @Test
    void theWaitsOfOneRequestShareTheBudget() throws Exception {
        refusals = Integer.MAX_VALUE;
        retryAfter = "6";

        assertThat(client().rawGet(PATH).statusCode()).isEqualTo(TOO_MANY_REQUESTS);
        assertThat(waits).containsExactly(Duration.ofSeconds(6), Duration.ofSeconds(6));
    }

    @Test
    void aRefusalThatNamesNoWaitFails() {
        refusals = 1;
        retryAfter = null;

        assertThatThrownBy(() -> client().rawGet(PATH)).isInstanceOf(IllegalStateException.class).hasMessageContaining("Retry-After");
        assertThat(waits).isEmpty();
    }

    private ApiClient client() {
        return new ApiClient("http://127.0.0.1:" + server.getAddress().getPort(), "", "", "", waits::add);
    }
}
