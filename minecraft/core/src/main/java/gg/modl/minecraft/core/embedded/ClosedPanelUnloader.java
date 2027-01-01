package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.util.PluginLogger;

import javax.management.JMException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

public final class ClosedPanelUnloader implements Consumer<WeakReference<ClassLoader>> {
    static final String G1 = "UseG1GC";
    static final String COLLECTION_INTERVAL = "G1PeriodicGCInterval";
    static final String NO_INTERVAL = "0";
    static final String SHORT_INTERVAL_MS = "200";
    static final String CONCURRENT_COLLECTOR = "G1 Concurrent GC";
    static final long PAUSES_UNTIL_A_NEW_COLLECTION_UNLOADED = 3;
    static final long LONGEST_WAIT_MS = 3_000;
    private static final long CHECK_EVERY_MS = 50;

    private final JvmFlags flags;
    private final LongSupplier concurrentPauses;
    private final LongSupplier nanoClock;
    private final Pause pause;
    private final PluginLogger logger;

    public ClosedPanelUnloader(PluginLogger logger) {
        this(JvmFlags.ofThisJvm(), ClosedPanelUnloader::concurrentPausesOfThisJvm, System::nanoTime, Thread::sleep, logger);
    }

    ClosedPanelUnloader(JvmFlags flags, LongSupplier concurrentPauses, LongSupplier nanoClock, Pause pause, PluginLogger logger) {
        this.flags = flags;
        this.concurrentPauses = concurrentPauses;
        this.nanoClock = nanoClock;
        this.pause = pause;
        this.logger = logger;
    }

    @Override
    public void accept(WeakReference<ClassLoader> panel) {
        if (panel.isEnqueued()) return;
        try {
            if (!Boolean.parseBoolean(flags.read(G1))) return;
            if (NO_INTERVAL.equals(flags.read(COLLECTION_INTERVAL))) {
                unloadWithShortInterval(panel);
            } else {
                awaitUnloaded(panel);
            }
        } catch (JMException | RuntimeException unsupported) {
            logger.debug("This JVM can't unload the closed panel early: " + unsupported);
        }
    }

    private void unloadWithShortInterval(WeakReference<ClassLoader> panel) throws JMException {
        try {
            flags.write(COLLECTION_INTERVAL, SHORT_INTERVAL_MS);
            awaitUnloaded(panel);
        } finally {
            if (SHORT_INTERVAL_MS.equals(flags.read(COLLECTION_INTERVAL))) flags.write(COLLECTION_INTERVAL, NO_INTERVAL);
        }
    }

    private void awaitUnloaded(WeakReference<ClassLoader> panel) {
        long started = nanoClock.getAsLong();
        long pausesBefore = concurrentPauses.getAsLong();
        try {
            while (!panel.isEnqueued() && concurrentPauses.getAsLong() - pausesBefore < PAUSES_UNTIL_A_NEW_COLLECTION_UNLOADED
                    && waitedMs(started) < LONGEST_WAIT_MS) {
                pause.sleep(CHECK_EVERY_MS);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        if (!panel.isEnqueued()) logger.debug("The closed panel is still loaded after " + waitedMs(started) + " ms.");
    }

    private long waitedMs(long started) {
        return TimeUnit.NANOSECONDS.toMillis(nanoClock.getAsLong() - started);
    }

    private static long concurrentPausesOfThisJvm() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .filter(collector -> collector.getName().equals(CONCURRENT_COLLECTOR))
                .mapToLong(GarbageCollectorMXBean::getCollectionCount)
                .sum();
    }

    interface Pause {
        void sleep(long millis) throws InterruptedException;
    }
}
