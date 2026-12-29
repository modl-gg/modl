package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.host.EmbeddedHostContract.Outputs;

import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

public final class EmbeddedServerHandle {
    private static final long CLOSE_TIMEOUT_SECONDS = 15;

    private final AutoCloseable server;
    private final URLClassLoader classLoader;
    private final EmbeddedServerLock lock;
    private final BackendEndpoint endpoint;
    private final PluginLogger logger;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final CountDownLatch released = new CountDownLatch(1);

    private EmbeddedServerHandle(AutoCloseable server, URLClassLoader classLoader, EmbeddedServerLock lock,
                                 BackendEndpoint endpoint, PluginLogger logger) {
        this.server = server;
        this.classLoader = classLoader;
        this.lock = lock;
        this.endpoint = endpoint;
        this.logger = logger;
    }

    static EmbeddedServerHandle start(List<Path> jars, EmbeddedServerLock lock, BackendEndpoint endpoint, PluginLogger logger,
                                      ServerEntrypoint entrypoint) throws Exception {
        URLClassLoader classLoader = IsolatedClassLoaderFactory.create(jars);
        AutoCloseable server;
        try {
            server = runInContextOf(classLoader, entrypoint);
        } catch (Throwable failure) {
            closeClassLoader(classLoader, logger);
            throw failure;
        }
        EmbeddedServerHandle handle = new EmbeddedServerHandle(server, classLoader, lock, endpoint, logger);
        try {
            Outputs.read(handle.outputs());
        } catch (IllegalArgumentException invalid) {
            handle.closeServer();
            closeClassLoader(classLoader, logger);
            throw new EmbeddedServerException(invalid.getMessage() + ". Replace the modl plugin jar with a matching build.", invalid);
        }
        return handle;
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

    public String publicUrl() {
        if (closed.get()) return "";
        try {
            return Outputs.read(outputs()).publicUrl();
        } catch (IllegalArgumentException invalid) {
            logger.debug("The built-in panel reported no public URL: " + invalid.getMessage());
            return "";
        }
    }

    public boolean close() {
        if (closed.compareAndSet(false, true)) {
            lock.progress();
            Thread stopper = new Thread(this::stop, "modl-embedded-server-stop");
            stopper.setDaemon(true);
            stopper.setContextClassLoader(classLoader);
            stopper.start();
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

    private void stop() {
        try {
            closeServer();
            closeClassLoader(classLoader, logger);
        } finally {
            lock.close();
            released.countDown();
        }
    }

    private void closeServer() {
        try {
            server.close();
        } catch (Exception e) {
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

    private Map<String, ?> outputs() {
        if (!(server instanceof Supplier)) return Collections.emptyMap();
        Object outputs = ((Supplier<?>) server).get();
        return outputs instanceof Map ? castOutputs((Map<?, ?>) outputs) : Collections.<String, Object>emptyMap();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ?> castOutputs(Map<?, ?> outputs) {
        return (Map<String, ?>) outputs;
    }
}
