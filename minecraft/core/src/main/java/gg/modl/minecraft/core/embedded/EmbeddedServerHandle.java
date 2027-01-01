package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.host.EmbeddedHostContract.Outputs;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

public final class EmbeddedServerHandle {
    private static final long CLOSE_TIMEOUT_SECONDS = 15;
    static final long ABANDON_AFTER_SECONDS = 60;
    private static final long MILLIS_PER_SECOND = 1000;

    private final AtomicReference<@Nullable RunningPanel> running;
    private final WeakReference<ClassLoader> loader;
    private final EmbeddedServerLock lock;
    private final BackendEndpoint endpoint;
    private final PluginLogger logger;
    private final long abandonAfterMillis;
    private final CountDownLatch released = new CountDownLatch(1);

    private EmbeddedServerHandle(RunningPanel panel, EmbeddedServerLock lock, BackendEndpoint endpoint, PluginLogger logger,
                                 long abandonAfterMillis) {
        this.running = new AtomicReference<>(panel);
        this.loader = new WeakReference<>(panel.classLoader, new ReferenceQueue<>());
        this.lock = lock;
        this.endpoint = endpoint;
        this.logger = logger;
        this.abandonAfterMillis = abandonAfterMillis;
    }

    static EmbeddedServerHandle start(List<Path> jars, EmbeddedServerLock lock, BackendEndpoint endpoint, PluginLogger logger,
                                      ServerEntrypoint entrypoint) throws Exception {
        return start(jars, lock, endpoint, logger, entrypoint, TimeUnit.SECONDS.toMillis(ABANDON_AFTER_SECONDS));
    }

    static EmbeddedServerHandle start(List<Path> jars, EmbeddedServerLock lock, BackendEndpoint endpoint, PluginLogger logger,
                                      ServerEntrypoint entrypoint, long abandonAfterMillis) throws Exception {
        URLClassLoader classLoader = IsolatedClassLoaderFactory.create(jars);
        AutoCloseable server;
        try {
            server = runInContextOf(classLoader, entrypoint);
        } catch (Throwable failure) {
            closeClassLoader(classLoader, logger);
            throw failure;
        }
        try {
            BackendEndpoint reported = Outputs.read(outputsOf(server)).pluginUrl()
                    .map(url -> BackendEndpoint.of(url, endpoint.getApiKey())).orElse(endpoint);
            return new EmbeddedServerHandle(new RunningPanel(server, classLoader), lock, reported, logger, abandonAfterMillis);
        } catch (IllegalArgumentException invalid) {
            close(server, logger);
            closeClassLoader(classLoader, logger);
            throw new EmbeddedServerException(invalid.getMessage() + ". Replace the modl plugin jar with a matching build.", invalid);
        }
    }

    private static AutoCloseable runInContextOf(URLClassLoader classLoader, ServerEntrypoint entrypoint) throws Exception {
        Thread current = Thread.currentThread();
        ClassLoader previousContextLoader = current.getContextClassLoader();
        current.setContextClassLoader(classLoader);
        try {
            return entrypoint.start(classLoader);
        } finally {
            current.setContextClassLoader(previousContextLoader);
        }
    }

    public BackendEndpoint endpoint() {
        return endpoint;
    }

    public WeakReference<ClassLoader> loader() {
        return loader;
    }

    public String publicUrl() {
        return report().map(Outputs::publicUrl).orElse("");
    }

    public boolean movingDatabase() {
        return report().map(Outputs::movingDatabase).orElse(false);
    }

    private Optional<Outputs> report() {
        RunningPanel panel = running.get();
        if (panel == null) return Optional.empty();
        try {
            return Optional.of(Outputs.read(outputsOf(panel.server)));
        } catch (IllegalArgumentException invalid) {
            logger.debug("The built-in panel reported nothing about itself: " + invalid.getMessage());
            return Optional.empty();
        }
    }

    public boolean close() {
        RunningPanel panel = running.getAndSet(null);
        if (panel != null) {
            lock.progress();
            startThread("modl-embedded-server-stop", EmbeddedServerHandle.class.getClassLoader(), () -> stop(panel));
        }
        return awaitStopped();
    }

    private boolean awaitStopped() {
        boolean stopped = false;
        try {
            stopped = released.await(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!stopped) logger.warning("The built-in panel did not stop within " + CLOSE_TIMEOUT_SECONDS + " seconds.");
        return stopped;
    }

    private void stop(RunningPanel panel) {
        try {
            if (!closedInTime(panel)) {
                logger.warning("The built-in panel still has not stopped after " + abandonAfterMillis / MILLIS_PER_SECOND
                        + " seconds. modl leaves it behind.");
            }
        } finally {
            lock.close();
            released.countDown();
        }
    }

    private boolean closedInTime(RunningPanel panel) {
        Thread closing = startThread("modl-embedded-server-close", panel.classLoader, () -> closeServerAndLibraries(panel));
        try {
            closing.join(abandonAfterMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return !closing.isAlive();
    }

    private static Thread startThread(String name, ClassLoader contextLoader, Runnable work) {
        Thread thread = new Thread(work, name);
        thread.setDaemon(true);
        thread.setContextClassLoader(contextLoader);
        thread.start();
        return thread;
    }

    private void closeServerAndLibraries(RunningPanel panel) {
        try {
            close(panel.server, logger);
        } finally {
            closeClassLoader(panel.classLoader, logger);
        }
    }

    private static void close(AutoCloseable server, PluginLogger logger) {
        try {
            server.close();
        } catch (Exception | LinkageError | VirtualMachineError e) {
            logger.warning("The built-in panel did not stop cleanly: " + e.getMessage());
        }
    }

    private static void closeClassLoader(URLClassLoader classLoader, PluginLogger logger) {
        try {
            classLoader.close();
        } catch (IOException e) {
            logger.warning("Could not release the built-in panel libraries: " + e.getMessage());
        }
    }

    private static Map<String, ?> outputsOf(AutoCloseable server) {
        if (!(server instanceof Supplier)) return Collections.emptyMap();
        Object outputs = ((Supplier<?>) server).get();
        return outputs instanceof Map ? castOutputs((Map<?, ?>) outputs) : Collections.<String, Object>emptyMap();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ?> castOutputs(Map<?, ?> outputs) {
        return (Map<String, ?>) outputs;
    }

    private static final class RunningPanel {
        private final AutoCloseable server;
        private final URLClassLoader classLoader;

        private RunningPanel(AutoCloseable server, URLClassLoader classLoader) {
            this.server = server;
            this.classLoader = classLoader;
        }
    }
}
