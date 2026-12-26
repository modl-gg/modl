package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.impl.menus.util.ChatInputManager;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.SyncRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.http.proto.SyncProtoMapper;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.proto.modl.v1.SyncData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncServiceBaselineFetchTest {
    private static final long WAIT_SECONDS = 5;

    private final UUID staff = UUID.randomUUID();
    private final FakePlatform platform = new FakePlatform();
    private final HeldSyncClient client = new HeldSyncClient();
    private final SyncService sync = new SyncService(SyncServiceContext.builder()
            .platform(platform)
            .httpClientHolder(TestHttpClients.connected(client))
            .cache(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())))
            .logger(new RecordingPluginLogger())
            .chatCommandLogService(new ChatCommandLogService())
            .panelUrl(PanelUrl.of("https://panel.example.com"))
            .chatInputManager(new ChatInputManager(platform, new LocaleManager()))
            .build());

    @AfterEach
    void tearDown() {
        client.release();
        sync.stop();
    }

    @Test
    void aFetchRequestedWhileAnotherIsInFlightRunsAgainAndSeesTheNewPlayer() throws InterruptedException {
        sync.setRealtimeConnected(true);
        sync.start();

        sync.runBaselineFetch("realtime connect");
        SyncRequest first = client.requests.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(first);
        assertTrue(first.getOnlinePlayers().isEmpty());

        platform.register(new AbstractPlayer(staff, "Mod", "203.0.113.5", true));
        sync.runBaselineFetch("staff 2FA check at join");
        client.release();

        SyncRequest second = client.requests.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(second);
        assertEquals(1, second.getOnlinePlayers().size());
        assertEquals(staff.toString(), second.getOnlinePlayers().get(0).getUuid());
        assertEquals("203.0.113.5", second.getOnlinePlayers().get(0).getIpAddress());
    }

    @Test
    void aFailedBaselineIsTriedAgainByThePeriodicRunWhileConnectedAndThenNoMore() throws InterruptedException {
        sync.setRealtimeConnected(true);
        sync.start();
        sync.runBaselineFetch("realtime connect");
        assertNotNull(client.requests.poll(WAIT_SECONDS, TimeUnit.SECONDS));

        client.answerLaterRequests();
        client.release();
        runPeriodicSync();
        assertEquals(1, client.requests.size());

        client.requests.clear();
        runPeriodicSync();
        assertTrue(client.requests.isEmpty());
    }

    private void runPeriodicSync() throws InterruptedException {
        CountDownLatch finished = new CountDownLatch(1);
        assertTrue(sync.submitRealtimeApply(sync::runPeriodicSync));
        assertTrue(sync.submitRealtimeApply(finished::countDown));
        assertTrue(finished.await(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    private static final class HeldSyncClient extends FakeModlHttpClient {
        private final BlockingQueue<SyncRequest> requests = new LinkedBlockingQueue<>();
        private final CompletableFuture<SyncResponse> firstResponse = new CompletableFuture<>();
        private final AtomicBoolean answeredFirst = new AtomicBoolean();
        private volatile boolean available;

        @Override
        public CompletableFuture<SyncResponse> sync(SyncRequest request) {
            requests.add(request);
            if (answeredFirst.compareAndSet(false, true)) return firstResponse;
            return available ? CompletableFuture.completedFuture(emptyAnswer()) : unavailable();
        }

        private void answerLaterRequests() {
            available = true;
        }

        private static SyncResponse emptyAnswer() {
            return SyncProtoMapper.toSyncResponse(gg.modl.proto.modl.v1.SyncResponse.newBuilder()
                    .setTimestamp("2026-06-15T14:00:00Z")
                    .setData(SyncData.getDefaultInstance())
                    .build());
        }

        private void release() {
            firstResponse.completeExceptionally(unavailableError());
        }

        private static CompletableFuture<SyncResponse> unavailable() {
            CompletableFuture<SyncResponse> failed = new CompletableFuture<>();
            failed.completeExceptionally(unavailableError());
            return failed;
        }

        private static PanelUnavailableException unavailableError() {
            return new PanelUnavailableException("/minecraft/sync", 503, "unavailable");
        }
    }
}
