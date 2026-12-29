package gg.modl.minecraft.core.embedded;

import gg.modl.update.host.HostLocks;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedServerLockReloadTest {
    private static final long IDLE_LIMIT_MILLIS = 600;
    private static final long PROGRESS_EVERY_MILLIS = 100;
    private static final long FOLLOW_MILLIS = 1_500;
    private static final long WAIT_SECONDS = 10;
    private static final int COLLECTION_ROUNDS = 50;
    private static final long CLEANER_PAUSE_MILLIS = 50;
    private static final long PROBE_SECONDS = 30;

    @TempDir
    Path folder;

    @BeforeEach
    void theFirstPluginOfThisServerCreatesTheRegistry() throws JMException {
        MBeanServer server = ManagementFactory.getPlatformMBeanServer();
        ObjectName registry = new ObjectName(HostLocks.REGISTRY_NAME);
        if (server.isRegistered(registry)) server.unregisterMBean(registry);
    }

    @Test
    void aReloadedPluginWaitsForThePreviousPluginsStartAndNeitherLoaderLeaks() throws Exception {
        Path file = folder.resolve("server/server.lock");
        URLClassLoader previousPlugin = pluginLoader();
        URLClassLoader reloadedPlugin = pluginLoader();
        Object previous = acquire(previousPlugin, file);
        CompletableFuture<Object> next = CompletableFuture.supplyAsync(() -> acquireUnchecked(reloadedPlugin, file));

        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(FOLLOW_MILLIS);
        while (System.nanoTime() < until) {
            invoke(previous, "progress");
            TimeUnit.MILLISECONDS.sleep(PROGRESS_EVERY_MILLIS);
        }
        assertFalse(next.isDone(), "the reloaded plugin gave up while the previous start still made progress");

        invoke(previous, "close");
        Object reloaded = next.get(WAIT_SECONDS, TimeUnit.SECONDS);
        assertEquals(LockProbeProcess.HELD, probe(file), "another process could take the reloaded plugin's lock");
        invoke(reloaded, "close");
        assertEquals(LockProbeProcess.FREE, probe(file));

        WeakReference<ClassLoader> previousLoader = new WeakReference<>(previousPlugin);
        previousPlugin.close();
        previousPlugin = null;
        previous = null;
        assertTrue(collected(previousLoader), "the previous plugin's class loader is still reachable");
        reloadedPlugin.close();
    }

    private static Object acquire(ClassLoader plugin, Path file) throws Exception {
        Class<?> lock = Class.forName(EmbeddedServerLock.class.getName(), true, plugin);
        Method acquire = lock.getDeclaredMethod("acquire", Path.class, BooleanSupplier.class, long.class);
        acquire.setAccessible(true);
        BooleanSupplier neverCancelled = () -> false;
        try {
            return acquire.invoke(null, file, neverCancelled, IDLE_LIMIT_MILLIS);
        } catch (InvocationTargetException failure) {
            throw new IllegalStateException(failure.getCause());
        }
    }

    private static Object acquireUnchecked(ClassLoader plugin, Path file) {
        try {
            return acquire(plugin, file);
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void invoke(Object lock, String method) throws Exception {
        Method target = lock.getClass().getDeclaredMethod(method);
        target.setAccessible(true);
        target.invoke(lock);
    }

    private static boolean collected(WeakReference<ClassLoader> loader) throws InterruptedException {
        for (int round = 0; round < COLLECTION_ROUNDS && loader.get() != null; round++) {
            System.gc();
            TimeUnit.MILLISECONDS.sleep(CLEANER_PAUSE_MILLIS);
        }
        return loader.get() == null;
    }

    private static int probe(Path file) throws Exception {
        String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        Process process = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                LockProbeProcess.class.getName(), file.toString()).start();
        assertTrue(process.waitFor(PROBE_SECONDS, TimeUnit.SECONDS), "the lock probe did not finish");
        return process.exitValue();
    }

    private static URLClassLoader pluginLoader() throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (!entry.isEmpty()) urls.add(Paths.get(entry).toUri().toURL());
        }
        return new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getSystemClassLoader().getParent());
    }
}
