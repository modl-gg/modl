package gg.modl.minecraft.features.reporter.hook;

import gg.modl.minecraft.api.anticheat.RegisteredAnticheat;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnticheatRegistryTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final List<String> warnings = new ArrayList<>();
    private final PluginLogger logger = new PluginLogger() {
        @Override
        public void info(String message) {
        }

        @Override
        public void warning(String message) {
            warnings.add(message);
        }

        @Override
        public void severe(String message) {
        }
    };
    private final FakeIntegration grim = new FakeIntegration("GrimAC");
    private final FakeIntegration vulcan = new FakeIntegration("Vulcan");
    private final RecordingSink sink = new RecordingSink();
    private final AtomicInteger changes = new AtomicInteger();
    private final AnticheatRegistry registry = new AnticheatRegistry(Arrays.<AnticheatIntegration>asList(grim, vulcan), logger);

    AnticheatRegistryTest() {
        registry.listen(changes::incrementAndGet);
    }

    @Test
    void enableAttachesOnlyTheInstalledIntegrations() {
        vulcan.installed = false;

        registry.enable(sink);

        assertEquals(1, grim.attached);
        assertEquals(0, vulcan.attached);
        assertTrue(registry.active());
        assertEquals(Collections.singletonList("GrimAC"), registry.detected());
    }

    @Test
    void aLateInstallAttachesOnRefreshAndReportsTheChange() {
        vulcan.installed = false;
        registry.enable(sink);

        vulcan.installed = true;
        registry.refresh();

        assertEquals(1, vulcan.attached);
        assertEquals(Arrays.asList("GrimAC", "Vulcan"), registry.detected());
        assertEquals(1, changes.get());
        registry.refresh();
        assertEquals(1, changes.get());
    }

    @Test
    void anUninstalledIntegrationIsDetachedOnRefresh() {
        registry.enable(sink);

        grim.installed = false;
        registry.refresh();

        assertEquals(1, grim.detached);
        assertEquals(Collections.singletonList("Vulcan"), registry.detected());
        assertEquals(1, changes.get());
    }

    @Test
    void aChangeInTheDetectedListIsReportedWhileTheIntegrationIsOff() {
        vulcan.installed = false;
        registry.refresh();
        registry.refresh();
        assertEquals(1, changes.get());

        vulcan.installed = true;
        registry.refresh();

        assertEquals(0, vulcan.attached);
        assertEquals(2, changes.get());
    }

    @Test
    void anIntegrationThatFailsToAttachIsNotRetriedUntilTheNextEnable() {
        grim.failure = new NoClassDefFoundError("ac/grim/grimac/api/GrimAbstractAPI");

        registry.enable(sink);
        registry.refresh();
        assertEquals(1, grim.attempts);
        assertEquals(1, warnings.size());

        grim.failure = null;
        registry.enable(sink);
        assertEquals(2, grim.attempts);
        assertEquals(1, grim.attached);
    }

    @Test
    void anIntegrationThatIsNotReadyYetIsRetriedOnRefresh() {
        grim.ready = false;
        registry.enable(sink);
        assertEquals(0, grim.attached);

        grim.ready = true;
        registry.refresh();

        assertEquals(1, grim.attached);
    }

    @Test
    void disableDetachesEverything() {
        registry.enable(sink);

        registry.disable();

        assertEquals(1, grim.detached);
        assertEquals(1, vulcan.detached);
        assertFalse(registry.active());
    }

    @Test
    void externalFlagsReachTheSinkOnlyWhileEnabled() {
        RegisteredAnticheat mine = registry.api().register("MyAnticheat");

        mine.flag(PLAYER, "Steve", "Reach", "3.4 blocks");
        assertEquals(0, sink.flags.size());

        registry.enable(sink);
        mine.flag(PLAYER, "Steve", "Reach", "3.4 blocks");
        assertEquals(Collections.singletonList("MyAnticheat Reach"), sink.flags);

        registry.disable();
        mine.flag(PLAYER, "Steve", "Reach", "3.4 blocks");
        assertEquals(1, sink.flags.size());
    }

    @Test
    void anUnregisteredHandleNoLongerFlagsOrIsDetected() {
        registry.enable(sink);
        RegisteredAnticheat mine = registry.api().register("MyAnticheat");
        assertTrue(registry.detected().contains("MyAnticheat"));

        mine.unregister();
        mine.flag(PLAYER, "Steve", "Reach", "3.4 blocks");

        assertEquals(0, sink.flags.size());
        assertFalse(registry.detected().contains("MyAnticheat"));
        assertEquals(2, changes.get());
    }

    @Test
    void registeringANameAgainReplacesTheOldHandle() {
        registry.enable(sink);
        RegisteredAnticheat before = registry.api().register("MyAnticheat");
        RegisteredAnticheat after = registry.api().register("myanticheat");

        before.flag(PLAYER, "Steve", "Reach", "old");
        before.unregister();
        after.flag(PLAYER, "Steve", "Reach", "new");

        assertEquals(Collections.singletonList("myanticheat Reach"), sink.flags);
        assertEquals(Arrays.asList("GrimAC", "Vulcan", "myanticheat"), registry.detected());
    }

    @Test
    void namesMustBeShortPrintableAndNotBuiltIn() {
        assertThrows(IllegalArgumentException.class, () -> registry.api().register(" "));
        assertThrows(IllegalArgumentException.class, () -> registry.api().register("A name that is longer than 32 chars"));
        assertThrows(IllegalArgumentException.class, () -> registry.api().register("Bad\nName"));
        assertThrows(IllegalArgumentException.class, () -> registry.api().register("grimac"));
    }

    @Test
    void flagsFromOtherThreadsDuringEnableAndDisableNeverFail() throws Exception {
        RegisteredAnticheat mine = registry.api().register("MyAnticheat");
        ExecutorService flaggers = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> running = new ArrayList<>();
        try {
            for (int thread = 0; thread < 4; thread++) {
                running.add(flaggers.submit(() -> {
                    start.await();
                    for (int flag = 0; flag < 2000; flag++) mine.flag(PLAYER, "Steve", "Reach", "x");
                    return null;
                }));
            }
            start.countDown();
            for (int round = 0; round < 200; round++) {
                registry.enable(sink);
                registry.disable();
            }
            for (Future<?> flagger : running) flagger.get(30, TimeUnit.SECONDS);
        } finally {
            flaggers.shutdownNow();
        }
    }

    private static final class FakeIntegration implements AnticheatIntegration {
        private final String name;
        private boolean installed = true;
        private boolean ready = true;
        private @Nullable Error failure;
        private int attempts;
        private int attached;
        private int detached;

        private FakeIntegration(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public boolean installed() {
            return installed;
        }

        @Override
        public @Nullable AnticheatAttachment attach(AnticheatFlagSink sink) {
            attempts++;
            Error thrown = failure;
            if (thrown != null) throw thrown;
            if (!ready) return null;
            attached++;
            return () -> detached++;
        }
    }

    private static final class RecordingSink implements AnticheatFlagSink {
        private final List<String> flags = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void flag(DetectionSource source, UUID player, String playerName, String check, String details) {
            flags.add(source + " " + check);
        }

        @Override
        public void skipped(DetectionSource source, String check, String playerName) {
        }
    }
}
