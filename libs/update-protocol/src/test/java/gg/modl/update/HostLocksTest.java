package gg.modl.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HostLocksTest {
    @TempDir
    Path directory;

    @Test
    void theRegistryMatchesItsFrozenFixture() {
        assertEquals(SurfaceFixtures.lines(SurfaceFixtures.HOST_LOCKS), SurfaceFixtures.hostLocks());
    }

    @Test
    void exclusiveActionsNeverOverlap() throws Exception {
        Path lock = directory.resolve("state.lock");
        int[] counter = {0};
        ExecutorService workers = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> runs = new ArrayList<>();
            for (int worker = 0; worker < 4; worker++) {
                runs.add(workers.submit(() -> {
                    for (int i = 0; i < 250; i++) {
                        HostLocks.exclusively(lock, () -> {
                            int seen = counter[0];
                            sleep(0);
                            counter[0] = seen + 1;
                            return null;
                        });
                    }
                    return null;
                }));
            }
            for (Future<?> run : runs) {
                run.get(60, TimeUnit.SECONDS);
            }
        } finally {
            workers.shutdownNow();
        }

        assertEquals(1000, counter[0]);
    }

    @Test
    void anotherCopyOfTheLibrarySharesTheRegistry() throws Exception {
        Path held = directory.resolve("run").resolve("copy");
        URL classes = HostLocks.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader other = new URLClassLoader(new URL[] {classes}, ClassLoader.getPlatformClassLoader())) {
            Class<?> otherLocks = other.loadClass(HostLocks.class.getName());
            Method markHeld = otherLocks.getMethod("markHeld", Path.class);
            Method releaseHeld = otherLocks.getMethod("releaseHeld", Path.class);

            markHeld.invoke(null, held);
            assertTrue(HostLocks.heldInThisProcess(held));
            releaseHeld.invoke(null, held);
            assertFalse(HostLocks.heldInThisProcess(held));
        }
    }

    @Test
    void aNewHoldWaitsWhileThePreviousOneMakesProgress() throws Exception {
        Path lock = directory.resolve("server.lock");
        HostLocks.Hold first = HostLocks.hold(lock, 2_000, () -> false);
        AtomicBoolean stop = new AtomicBoolean();
        Thread reporter = new Thread(() -> {
            while (!stop.get()) {
                first.progress();
                sleep(100);
            }
            first.close();
        });
        reporter.start();
        ExecutorService waiter = Executors.newSingleThreadExecutor();
        try {
            Future<HostLocks.Hold> second = waiter.submit(() -> HostLocks.hold(lock, 2_000, () -> false));
            sleep(3_000);
            assertFalse(second.isDone());

            stop.set(true);
            try (HostLocks.Hold acquired = second.get(10, TimeUnit.SECONDS)) {
                assertEquals(CopyLockProbe.HELD, probeFromAnotherProcess(lock));
            }
            assertEquals(CopyLockProbe.FREE, probeFromAnotherProcess(lock));
        } finally {
            stop.set(true);
            reporter.join(10_000);
            waiter.shutdownNow();
        }
    }

    @Test
    void aHoldIsRefusedWhenThePreviousOneStopsMakingProgress() throws Exception {
        Path lock = directory.resolve("server.lock");
        try (HostLocks.Hold stuck = HostLocks.hold(lock, 60_000, () -> false)) {
            assertThrows(HostLocks.HoldRefusedException.class, () -> HostLocks.hold(lock, 500, () -> false));
        }
    }

    @Test
    void aCancelledWaitIsRefused() throws Exception {
        Path lock = directory.resolve("server.lock");
        try (HostLocks.Hold first = HostLocks.hold(lock, 60_000, () -> false)) {
            first.progress();
            assertThrows(HostLocks.HoldRefusedException.class, () -> HostLocks.hold(lock, 60_000, () -> true));
        }
    }

    @Test
    void givingUpBehindAnOlderHolderInThisProcessKeepsOneChannelAndNeverReleasesItsLock() throws Exception {
        Path lock = directory.resolve("older").resolve("server.lock");
        Files.createDirectories(lock.getParent());
        try (FileChannel olderStart = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock olderLock = olderStart.lock()) {
            assertThrows(HostLocks.HoldRefusedException.class, () -> HostLocks.hold(lock, 300, () -> false));
            FileChannel kept = HostLocks.keptChannelFor(lock);
            assertNotNull(kept);
            for (int reload = 0; reload < 5; reload++) {
                assertThrows(HostLocks.HoldRefusedException.class, () -> HostLocks.hold(lock, 300, () -> false));
                assertSame(kept, HostLocks.keptChannelFor(lock));
            }
            assertThrows(HostLocks.HoldRefusedException.class, () -> HostLocks.hold(lock, 60_000, () -> true));
            assertSame(kept, HostLocks.keptChannelFor(lock));
            assertTrue(kept.isOpen());
            assertTrue(olderLock.isValid());
            assertEquals(CopyLockProbe.HELD, probeFromAnotherProcess(lock));
        }

        try (HostLocks.Hold acquired = HostLocks.hold(lock, 300, () -> false)) {
            assertNull(HostLocks.keptChannelFor(lock));
            assertEquals(CopyLockProbe.HELD, probeFromAnotherProcess(lock));
        }
        assertEquals(CopyLockProbe.FREE, probeFromAnotherProcess(lock));
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String probeFromAnotherProcess(Path lockFile) throws Exception {
        Path java = Paths.get(System.getProperty("java.home"), "bin", "java");
        Path classes = Paths.get(CopyLockProbe.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Process probe = new ProcessBuilder(java.toString(), "-cp", classes.toString(), CopyLockProbe.class.getName(),
            lockFile.toString()).redirectErrorStream(true).start();
        try (BufferedReader output = new BufferedReader(new InputStreamReader(probe.getInputStream(), StandardCharsets.UTF_8))) {
            String answer = output.readLine();
            assertTrue(probe.waitFor(30, TimeUnit.SECONDS));
            return answer;
        } finally {
            probe.destroyForcibly();
        }
    }
}
