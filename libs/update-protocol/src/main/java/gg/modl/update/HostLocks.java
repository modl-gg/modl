package gg.modl.update;

import org.jspecify.annotations.Nullable;

import javax.management.InstanceAlreadyExistsException;
import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import javax.management.modelmbean.InvalidTargetObjectTypeException;
import javax.management.modelmbean.ModelMBeanInfoSupport;
import javax.management.modelmbean.ModelMBeanOperationInfo;
import javax.management.modelmbean.RequiredModelMBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

public final class HostLocks {
    public static final String REGISTRY_NAME = "gg.modl:type=HostLocks";
    public static final String REGISTRY_OPERATION = "putIfAbsent";

    private static final String OBJECT = Object.class.getName();
    private static final long RETRY_MILLIS = 250;

    private HostLocks() {
    }

    public interface LockedAction<T extends @Nullable Object> {
        T run() throws IOException;
    }

    public static <T extends @Nullable Object> T exclusively(Path lockFile, LockedAction<T> action) throws IOException {
        String key = key(lockFile);
        Semaphore permit = permit(key);
        permit.acquireUninterruptibly();
        try {
            Files.createDirectories(parentOf(lockFile));
            try (FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 FileLock ignored = channel.lock()) {
                return action.run();
            }
        } finally {
            permit.release();
        }
    }

    public static Hold hold(Path lockFile, long idleLimitMillis, BooleanSupplier cancelled) throws IOException {
        String key = key(lockFile);
        Semaphore permit = permit(key);
        AtomicLong progress = shared(RegistryEntry.PROGRESS.key(key), new AtomicLong(System.currentTimeMillis()));
        while (!tryAcquire(permit)) {
            requireNotCancelled(cancelled);
            long idle = System.currentTimeMillis() - progress.get();
            if (idle > idleLimitMillis) {
                throw new HoldRefusedException("The previous start in this server has made no progress for "
                    + TimeUnit.MILLISECONDS.toSeconds(idle) + " seconds and still uses " + parentOf(lockFile) + ".");
            }
        }
        try {
            progress.set(System.currentTimeMillis());
            return new Hold(permit, progress, lockOtherProcesses(lockFile, idleLimitMillis, cancelled));
        } catch (IOException | RuntimeException e) {
            permit.release();
            throw e;
        }
    }

    public static void markHeld(Path path) {
        heldPaths().add(key(path));
    }

    public static void releaseHeld(Path path) {
        heldPaths().remove(key(path));
    }

    public static boolean heldInThisProcess(Path path) {
        return heldPaths().contains(key(path));
    }

    private static FileChannel lockOtherProcesses(Path lockFile, long idleLimitMillis, BooleanSupplier cancelled) throws IOException {
        Files.createDirectories(parentOf(lockFile));
        AtomicReference<@Nullable FileChannel> kept = keptChannel(key(lockFile));
        FileChannel channel = reuseOrOpen(kept.getAndSet(null), lockFile);
        long waitedSince = System.currentTimeMillis();
        while (true) {
            FileLock lock;
            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException heldByAnOlderStartInThisProcess) {
                if (System.currentTimeMillis() - waitedSince > idleLimitMillis) {
                    kept.set(channel);
                    throw new HoldRefusedException("An older modl start in this server still uses " + parentOf(lockFile)
                        + ". Restart the server.");
                }
                pause(cancelled, channel, kept);
                continue;
            } catch (IOException | RuntimeException e) {
                channel.close();
                throw e;
            }
            if (lock != null) {
                return channel;
            }
            channel.close();
            throw new HoldRefusedException("Another process is using " + parentOf(lockFile) + ".");
        }
    }

    private static FileChannel reuseOrOpen(@Nullable FileChannel kept, Path lockFile) throws IOException {
        if (kept != null && kept.isOpen()) {
            return kept;
        }
        return FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    }

    private static void pause(BooleanSupplier cancelled, FileChannel waitingChannel, AtomicReference<@Nullable FileChannel> kept) {
        try {
            TimeUnit.MILLISECONDS.sleep(RETRY_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            kept.set(waitingChannel);
            throw new HoldRefusedException("Interrupted while waiting for the previous start to stop");
        }
        if (cancelled.getAsBoolean()) {
            kept.set(waitingChannel);
            throw new HoldRefusedException("The start was cancelled");
        }
    }

    private static boolean tryAcquire(Semaphore permit) {
        try {
            return permit.tryAcquire(RETRY_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HoldRefusedException("Interrupted while waiting for the previous start to stop");
        }
    }

    private static void requireNotCancelled(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) {
            throw new HoldRefusedException("The start was cancelled");
        }
    }

    private static Semaphore permit(String key) {
        return shared(RegistryEntry.PERMIT.key(key), new Semaphore(1));
    }

    private static Set<String> heldPaths() {
        return shared(RegistryEntry.HELD_PATHS.key(""), Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>()));
    }

    private static AtomicReference<@Nullable FileChannel> keptChannel(String key) {
        return HostLocks.<AtomicReference<@Nullable FileChannel>>shared(RegistryEntry.KEPT_CHANNEL.key(key),
            new AtomicReference<@Nullable FileChannel>());
    }

    static @Nullable FileChannel keptChannelFor(Path lockFile) {
        return keptChannel(key(lockFile)).get();
    }

    @SuppressWarnings("unchecked")
    static <T> T shared(String key, T created) {
        MBeanServer server = ManagementFactory.getPlatformMBeanServer();
        ObjectName name = registryName();
        try {
            if (!server.isRegistered(name)) {
                register(server, name);
            }
            Object existing = server.invoke(name, REGISTRY_OPERATION, new Object[] {key, created}, new String[] {OBJECT, OBJECT});
            return existing == null ? created : (T) existing;
        } catch (JMException e) {
            throw new IllegalStateException("The modl lock registry is not available", e);
        }
    }

    private static void register(MBeanServer server, ObjectName name) throws JMException {
        ConcurrentHashMap<String, Object> entries = new ConcurrentHashMap<String, Object>();
        ModelMBeanOperationInfo putIfAbsent;
        try {
            putIfAbsent = new ModelMBeanOperationInfo(REGISTRY_OPERATION,
                ConcurrentHashMap.class.getMethod(REGISTRY_OPERATION, Object.class, Object.class));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("ConcurrentHashMap has no putIfAbsent", e);
        }
        ModelMBeanInfoSupport info = new ModelMBeanInfoSupport(ConcurrentHashMap.class.getName(), "modl host locks", null, null,
            new ModelMBeanOperationInfo[] {putIfAbsent}, null);
        RequiredModelMBean registry = new RequiredModelMBean(info);
        try {
            registry.setManagedResource(entries, "ObjectReference");
        } catch (InvalidTargetObjectTypeException e) {
            throw new IllegalStateException("The lock registry could not manage its entries", e);
        }
        try {
            server.registerMBean(registry, name);
        } catch (InstanceAlreadyExistsException registeredByAnotherStart) {
            return;
        }
    }

    private static ObjectName registryName() {
        try {
            return new ObjectName(REGISTRY_NAME);
        } catch (JMException e) {
            throw new IllegalStateException("Invalid lock registry name", e);
        }
    }

    private static String key(Path path) {
        return path.toAbsolutePath().normalize().toString();
    }

    private static Path parentOf(Path file) {
        Path parent = file.toAbsolutePath().normalize().getParent();
        if (parent == null) {
            throw new IllegalArgumentException("A lock file needs a parent directory: " + file);
        }
        return parent;
    }

    public enum RegistryEntry {
        PERMIT("permit:", true, Semaphore.class),
        PROGRESS("progress:", true, AtomicLong.class),
        HELD_PATHS("held-paths", false, Set.class),
        KEPT_CHANNELS("kept-channels", false, List.class),
        KEPT_CHANNEL("kept-channel:", true, AtomicReference.class);

        private final String name;
        private final boolean perPath;
        private final Class<?> type;

        RegistryEntry(String name, boolean perPath, Class<?> type) {
            this.name = name;
            this.perPath = perPath;
            this.type = type;
        }

        public String key(String path) {
            return perPath ? name + path : name;
        }

        public String fixtureLine() {
            return name + (perPath ? "<path>" : "") + " " + type.getName();
        }
    }

    public static final class Hold implements AutoCloseable {
        private final Semaphore permit;
        private final AtomicLong progress;
        private final FileChannel channel;
        private boolean closed;

        private Hold(Semaphore permit, AtomicLong progress, FileChannel channel) {
            this.permit = permit;
            this.progress = progress;
            this.channel = channel;
        }

        public void progress() {
            progress.set(System.currentTimeMillis());
        }

        @Override
        public synchronized void close() {
            if (closed) {
                return;
            }
            closed = true;
            try {
                channel.close();
            } catch (IOException ignored) {
                return;
            } finally {
                permit.release();
            }
        }
    }

    public static final class HoldRefusedException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        HoldRefusedException(String message) {
            super(message);
        }
    }
}
