package gg.modl.minecraft.core.embedded;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedServerLockTest {
    private static final long WAIT_SECONDS = 10;
    private static final long IDLE_LIMIT_MILLIS = 600;
    private static final long PROGRESS_EVERY_MILLIS = 100;
    private static final long FOLLOW_MILLIS = 1_500;

    @TempDir
    Path folder;

    @Test
    void aSecondHolderInTheSameJvmWaitsUntilTheFirstReleases() throws Exception {
        Path file = folder.resolve("server/server.lock");
        EmbeddedServerLock first = EmbeddedServerLock.acquire(file, () -> false);

        CompletableFuture<EmbeddedServerLock> second = CompletableFuture.supplyAsync(() -> EmbeddedServerLock.acquire(file, () -> false));
        TimeUnit.MILLISECONDS.sleep(PROGRESS_EVERY_MILLIS * 5);
        assertFalse(second.isDone());

        first.close();

        second.get(WAIT_SECONDS, TimeUnit.SECONDS).close();
    }

    @Test
    void aWaitingHolderGivesUpWhenItsStartIsCancelled() throws Exception {
        Path file = folder.resolve("server.lock");
        AtomicBoolean cancelled = new AtomicBoolean();
        try (EmbeddedServerLock held = EmbeddedServerLock.acquire(file, () -> false)) {
            CompletableFuture<EmbeddedServerLock> waiting = CompletableFuture.supplyAsync(
                    () -> EmbeddedServerLock.acquire(file, cancelled::get));

            cancelled.set(true);

            ExecutionException failure = assertThrows(ExecutionException.class, () -> waiting.get(WAIT_SECONDS, TimeUnit.SECONDS));
            assertInstanceOf(CancellationException.class, failure.getCause());
        }
        EmbeddedServerLock.acquire(file, () -> false).close();
    }

    @Test
    void theWaitFollowsThePreviousStartsProgressAndLeavesNoChannelOrThread() throws Exception {
        Path file = folder.resolve("server/server.lock");
        Set<String> threadsBefore = modlThreads();
        EmbeddedServerLock previous = EmbeddedServerLock.acquire(file, () -> false);
        CompletableFuture<EmbeddedServerLock> next = CompletableFuture.supplyAsync(
                () -> EmbeddedServerLock.acquire(file, () -> false, IDLE_LIMIT_MILLIS));

        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(FOLLOW_MILLIS);
        while (System.nanoTime() < until) {
            previous.progress();
            TimeUnit.MILLISECONDS.sleep(PROGRESS_EVERY_MILLIS);
        }
        assertFalse(next.isDone(), "the next start gave up while the previous one still made progress");

        previous.close();
        next.get(WAIT_SECONDS, TimeUnit.SECONDS).close();

        assertNull(HostLockRegistry.keptChannel(file));
        Set<String> started = modlThreads();
        started.removeAll(threadsBefore);
        assertTrue(started.isEmpty(), started.toString());
    }

    @Test
    void aPreviousStartThatMakesNoProgressIsReportedOnceItsIdleLimitRunsOut() {
        Path file = folder.resolve("server/server.lock");
        try (EmbeddedServerLock held = EmbeddedServerLock.acquire(file, () -> false)) {
            EmbeddedServerException failure = assertThrows(EmbeddedServerException.class,
                    () -> EmbeddedServerLock.acquire(file, () -> false, IDLE_LIMIT_MILLIS));

            assertTrue(failure.getMessage().startsWith("The built-in panel cannot start: The previous start in this server has made"
                    + " no progress for"), failure.getMessage());
        }
    }

    @Test
    void anOlderPluginThatLockedTheFileItselfIsWaitedForAndThenReported() throws Exception {
        Path file = folder.resolve("server/server.lock");
        Files.createDirectories(file.getParent());
        try (FileChannel olderPlugin = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock ignored = olderPlugin.lock()) {
            EmbeddedServerException failure = assertThrows(EmbeddedServerException.class,
                    () -> EmbeddedServerLock.acquire(file, () -> false, IDLE_LIMIT_MILLIS));

            assertTrue(failure.getMessage().contains("An older modl start in this server still uses"), failure.getMessage());
        }
        EmbeddedServerLock.acquire(file, () -> false, IDLE_LIMIT_MILLIS).close();
    }

    @Test
    void anOlderPluginThatReleasesItsLockWhileWaitedForIsFollowed() throws Exception {
        Path file = folder.resolve("server/server.lock");
        Files.createDirectories(file.getParent());
        FileChannel olderPlugin = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        olderPlugin.lock();
        BooleanSupplier neverCancelled = () -> false;
        CompletableFuture<EmbeddedServerLock> next = CompletableFuture.supplyAsync(
                () -> EmbeddedServerLock.acquire(file, neverCancelled, TimeUnit.SECONDS.toMillis(WAIT_SECONDS)));
        TimeUnit.MILLISECONDS.sleep(PROGRESS_EVERY_MILLIS * 3);

        olderPlugin.close();

        next.get(WAIT_SECONDS, TimeUnit.SECONDS).close();
    }

    @Test
    void aLockFileThatCannotBeCreatedNamesTheFileAndItsFolder() throws Exception {
        Path parent = Files.createFile(folder.resolve("server"));
        Path file = parent.resolve("server.lock");

        EmbeddedServerException failure = assertThrows(EmbeddedServerException.class,
                () -> EmbeddedServerLock.acquire(file, () -> false));

        assertTrue(failure.getMessage().startsWith("Could not create " + file + " ("), failure.getMessage());
        assertTrue(failure.getMessage().endsWith("Free disk space or fix the permissions of " + parent
                + "; modl tries again on the next start."), failure.getMessage());
        assertEquals(FailureClass.ACQUISITION, failure.failureClass());
    }

    private static Set<String> modlThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(Thread::isAlive)
                .map(Thread::getName)
                .filter(name -> name.startsWith("modl-"))
                .collect(Collectors.toSet());
    }
}
