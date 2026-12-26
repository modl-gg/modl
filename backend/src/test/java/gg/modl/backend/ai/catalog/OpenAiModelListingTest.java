package gg.modl.backend.ai.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiProviderCallFactory;
import gg.modl.backend.ai.http.LocalAiServer;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiModelInfo;
import gg.modl.backend.support.MutableClock;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class OpenAiModelListingTest {
    private static final String KEY = "sk-test-0123456789";
    private static final String TWO_MODELS = "{\"data\":[{\"id\":\"whisper-b\"},{\"id\":\"Whisper-a\"}]}";

    private final OpenAiModelListing listing = new OpenAiModelListing(AiProviderCallFactory.local(new AiConnectScopes()),
        new MutableClock(Instant.parse("2026-12-01T12:00:00Z")));

    @Test
    void aListIsSortedCachedAndOfferedInFull() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/models", 200, TWO_MODELS);

            AiModelCatalog first = listing.list(server.baseUrl(), KEY, false);

            assertThat(first.models()).extracting(AiModelInfo::id).containsExactly("Whisper-a", "whisper-b");
            assertThat(first.models()).allMatch(AiModelInfo::chatCapable);
            assertThat(first.complete()).isTrue();
            assertThat(listing.list(server.baseUrl(), KEY, false)).isEqualTo(first);
            assertThat(server.requests()).hasSize(1);
            assertThat(server.requests().getFirst().header("Authorization")).isEqualTo("Bearer " + KEY);
        }
    }

    @Test
    void aRejectedKeyShowsNothingFromTheCache() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            answerThen(server, 401);
            listing.list(server.baseUrl(), KEY, false);

            AiModelCatalog refused = listing.list(server.baseUrl(), KEY, true);

            assertThat(refused.models()).isEmpty();
            assertThat(refused.failure()).isEqualTo(AiFailureKind.AUTH);
        }
    }

    @Test
    void aProviderErrorServesTheCachedList() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            answerThen(server, 500);
            listing.list(server.baseUrl(), KEY, false);

            AiModelCatalog served = listing.list(server.baseUrl(), KEY, true);

            assertThat(served.models()).hasSize(2);
            assertThat(served.stale()).isTrue();
            assertThat(served.failure()).isEqualTo(AiFailureKind.PROVIDER_ERROR);
        }
    }

    @Test
    void aListThatWasCutIsIncomplete() throws Exception {
        String models = IntStream.rangeClosed(0, 2_000).mapToObj(index -> "{\"id\":\"m" + index + "\"}").collect(Collectors.joining(","));
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/models", 200, "{\"data\":[" + models + "]}");

            AiModelCatalog cut = listing.list(server.baseUrl(), KEY, false);

            assertThat(cut.models()).hasSize(2_000);
            assertThat(cut.complete()).isFalse();
        }
    }

    @Test
    void callersAtTheSameTimeShareOneRequest() throws Exception {
        CountDownLatch asked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (LocalAiServer server = LocalAiServer.start()) {
            server.on("/models", exchange -> {
                asked.countDown();
                await(release);
                LocalAiServer.respond(exchange, 200, TWO_MODELS);
            });
            CompletableFuture<AiModelCatalog> first = new CompletableFuture<>();
            Thread.ofVirtual().start(() -> first.complete(listing.list(server.baseUrl(), KEY, true)));
            assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();
            CompletableFuture<AiModelCatalog> second = new CompletableFuture<>();
            Thread waiting = Thread.ofPlatform().start(() -> second.complete(listing.list(server.baseUrl(), KEY, true)));
            awaitParked(waiting);

            release.countDown();

            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(first.get(10, TimeUnit.SECONDS));
            assertThat(server.requests()).hasSize(1);
        }
    }

    private static void answerThen(LocalAiServer server, int laterStatus) {
        AtomicInteger calls = new AtomicInteger();
        server.on("/models", exchange -> {
            boolean first = calls.getAndIncrement() == 0;
            LocalAiServer.respond(exchange, first ? 200 : laterStatus, first ? TWO_MODELS : "{}");
        });
    }

    private static void awaitParked(Thread waiting) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (waiting.getState() != Thread.State.WAITING) {
            assertThat(System.nanoTime()).as("the second caller waits for the first").isLessThan(deadline);
            Thread.sleep(10);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(15, TimeUnit.SECONDS);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }
}
