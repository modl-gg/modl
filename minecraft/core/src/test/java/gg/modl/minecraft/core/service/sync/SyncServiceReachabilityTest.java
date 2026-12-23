package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.impl.menus.util.ChatInputManager;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.SyncRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.boot.VersionMismatchFailure;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.BackendReachability;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.update.VersionCompatibility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncServiceReachabilityTest {
    private static final long WAIT_SECONDS = 5;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final RecordingReachability reachability = new RecordingReachability();
    private final List<SyncService> started = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (SyncService sync : started) sync.stop();
    }

    @Test
    void anUnreachableBackendIsReportedToTheLinkWatchInsteadOfTheConsole() throws InterruptedException {
        SyncService sync = start(new PanelUnavailableException("/minecraft/sync", -1, "V3 API unreachable: UnknownHostException - modl"));

        sync.runBaselineFetch("test");

        assertEquals("unreachable", reachability.outcomes.poll(WAIT_SECONDS, TimeUnit.SECONDS));
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void aBackendThatAnswersWithAKnownStateCountsAsReached() throws InterruptedException {
        SyncService sync = start(new PanelUnavailableException("/minecraft/sync", 503, "moving", "DATABASE_MOVING"));

        sync.runBaselineFetch("test");

        assertEquals("answered", reachability.outcomes.poll(WAIT_SECONDS, TimeUnit.SECONDS));
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void aVersionRefusalCountsAsReachedWithoutAConsoleWarning() throws InterruptedException {
        SyncService sync = start(ApiFailures.versionRefused(new VersionMismatchFailure(VersionCompatibility.PLUGIN_OLDER,
                "3.0.0", "3.1.0", "http://modl:8080")));

        sync.runBaselineFetch("test");

        assertEquals("answered", reachability.outcomes.poll(WAIT_SECONDS, TimeUnit.SECONDS));
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    private SyncService start(RuntimeException failure) {
        FakePlatform platform = new FakePlatform();
        SyncService sync = new SyncService(SyncServiceContext.builder()
                .platform(platform)
                .httpClientHolder(TestHttpClients.connected(new FailingSyncClient(failure)))
                .cache(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())))
                .logger(logger)
                .chatCommandLogService(new ChatCommandLogService())
                .chatInputManager(new ChatInputManager(platform, new LocaleManager()))
                .reachability(reachability)
                .build());
        started.add(sync);
        sync.setRealtimeConnected(true);
        sync.start();
        return sync;
    }

    private static final class FailingSyncClient extends FakeModlHttpClient {
        private final RuntimeException failure;

        private FailingSyncClient(RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        public CompletableFuture<SyncResponse> sync(SyncRequest request) {
            CompletableFuture<SyncResponse> failed = new CompletableFuture<>();
            failed.completeExceptionally(failure);
            return failed;
        }
    }

    private static final class RecordingReachability implements BackendReachability {
        private final BlockingQueue<String> outcomes = new LinkedBlockingQueue<>();

        @Override
        public void answered() {
            outcomes.add("answered");
        }

        @Override
        public void unreachable() {
            outcomes.add("unreachable");
        }
    }
}
