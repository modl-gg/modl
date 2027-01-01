package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import javax.management.InstanceNotFoundException;
import javax.management.JMException;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClosedPanelUnloaderTest {
    private static final List<String> SHORTENED_AND_RESTORED = Arrays.asList(ClosedPanelUnloader.SHORT_INTERVAL_MS,
            ClosedPanelUnloader.NO_INTERVAL);

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final AtomicLong waitedMs = new AtomicLong();
    private final AtomicLong concurrentPauses = new AtomicLong(12);
    private final ClassLoader loader = new ClassLoader() { };
    private final WeakReference<ClassLoader> panel = new WeakReference<>(loader, new ReferenceQueue<>());
    private final FakeFlags flags = new FakeFlags();

    @Test
    void theIntervalIsRestoredAsSoonAsThePanelIsUnloaded() {
        unloader(millis -> {
            waitedMs.addAndGet(millis);
            panel.enqueue();
        }).accept(panel);

        assertEquals(SHORTENED_AND_RESTORED, flags.written);
        assertTrue(waitedMs.get() < ClosedPanelUnloader.LONGEST_WAIT_MS, waitedMs.toString());
        assertEquals(Collections.emptyList(), logger.debugs());
    }

    @Test
    void theIntervalIsRestoredWhenThePanelIsNotUnloadedInTime() {
        unloader(waitedMs::addAndGet).accept(panel);

        assertEquals(SHORTENED_AND_RESTORED, flags.written);
        assertEquals(ClosedPanelUnloader.LONGEST_WAIT_MS, waitedMs.get());
        assertEquals(Collections.singletonList("The closed panel is still loaded after 3000 ms."), logger.debugs());
        assertOnlyDebugLines();
    }

    @Test
    void theWaitEndsOnceACollectionThatBeganAfterTheCloseHasUnloadedWhatItCould() {
        unloader(millis -> {
            waitedMs.addAndGet(millis);
            concurrentPauses.incrementAndGet();
        }).accept(panel);

        assertEquals(SHORTENED_AND_RESTORED, flags.written);
        assertEquals(12 + ClosedPanelUnloader.PAUSES_UNTIL_A_NEW_COLLECTION_UNLOADED, concurrentPauses.get());
        assertEquals(Collections.singletonList("The closed panel is still loaded after " + waitedMs + " ms."), logger.debugs());
    }

    @Test
    void aPanelThatIsAlreadyUnloadedIsNotWaitedFor() {
        panel.enqueue();

        unloader(waitedMs::addAndGet).accept(panel);

        assertNothingHappened();
    }

    @Test
    void theIntervalIsRestoredWhenTheWaitFails() {
        unloader(millis -> {
            throw new IllegalStateException("no sleep");
        }).accept(panel);

        assertEquals(SHORTENED_AND_RESTORED, flags.written);
        assertOnlyDebugLines();
    }

    @Test
    void anInterruptEndsTheWaitAndIsKept() {
        unloader(millis -> {
            throw new InterruptedException();
        }).accept(panel);

        assertTrue(Thread.interrupted());
        assertEquals(SHORTENED_AND_RESTORED, flags.written);
    }

    @Test
    void anIntervalTheHostSetIsLeftAlone() {
        flags.values.put(ClosedPanelUnloader.COLLECTION_INTERVAL, "60000");

        unloader(waitedMs::addAndGet).accept(panel);

        assertEquals(Collections.emptyList(), flags.written);
        assertEquals(ClosedPanelUnloader.LONGEST_WAIT_MS, waitedMs.get());
    }

    @Test
    void anIntervalSomeoneElseSetDuringTheWaitIsKept() {
        unloader(millis -> {
            waitedMs.addAndGet(millis);
            flags.values.put(ClosedPanelUnloader.COLLECTION_INTERVAL, "60000");
        }).accept(panel);

        assertEquals(Collections.singletonList(ClosedPanelUnloader.SHORT_INTERVAL_MS), flags.written);
        assertEquals("60000", flags.values.get(ClosedPanelUnloader.COLLECTION_INTERVAL));
    }

    @Test
    void anotherCollectorIsLeftAlone() {
        flags.values.put(ClosedPanelUnloader.G1, "false");

        unloader(waitedMs::addAndGet).accept(panel);

        assertNothingHappened();
    }

    @Test
    void aJvmWithoutTheFlagIsLeftAlone() {
        flags.values.remove(ClosedPanelUnloader.COLLECTION_INTERVAL);

        unloader(waitedMs::addAndGet).accept(panel);

        assertNothingHappened();
    }

    @Test
    void aJvmWithoutTheDiagnosticsIsLeftAlone() {
        flags.values.clear();

        unloader(waitedMs::addAndGet).accept(panel);

        assertNothingHappened();
    }

    @Test
    void aFlagThatCannotBeChangedIsLeftAlone() {
        flags.writable = false;

        unloader(waitedMs::addAndGet).accept(panel);

        assertNothingHappened();
    }

    @Test
    void theFlagsOfThisJvmCanBeReadAndChanged() throws Exception {
        JvmFlags jvm = JvmFlags.ofThisJvm();
        String before = jvm.read("HeapDumpOnOutOfMemoryError");
        String other = String.valueOf(!Boolean.parseBoolean(before));
        try {
            jvm.write("HeapDumpOnOutOfMemoryError", other);

            assertEquals(other, jvm.read("HeapDumpOnOutOfMemoryError"));
        } finally {
            jvm.write("HeapDumpOnOutOfMemoryError", before);
        }
        assertThrows(RuntimeException.class, () -> jvm.read("NoSuchFlagInAnyJvm"));
        assertThrows(RuntimeException.class, () -> jvm.write("MaxHeapSize", "1"));
    }

    private ClosedPanelUnloader unloader(ClosedPanelUnloader.Pause pause) {
        return new ClosedPanelUnloader(flags, concurrentPauses::get, () -> TimeUnit.MILLISECONDS.toNanos(waitedMs.get()), pause, logger);
    }

    private void assertNothingHappened() {
        assertEquals(Collections.emptyList(), flags.written);
        assertEquals(0, waitedMs.get());
        assertOnlyDebugLines();
    }

    private void assertOnlyDebugLines() {
        assertEquals(Collections.emptyList(), logger.infos());
        assertEquals(Collections.emptyList(), logger.warnings());
        assertFalse(Thread.currentThread().isInterrupted());
    }

    private static final class FakeFlags implements JvmFlags {
        private final Map<String, String> values = new HashMap<>();
        private final List<String> written = new ArrayList<>();
        private boolean writable = true;

        private FakeFlags() {
            values.put(ClosedPanelUnloader.G1, "true");
            values.put(ClosedPanelUnloader.COLLECTION_INTERVAL, ClosedPanelUnloader.NO_INTERVAL);
        }

        @Override
        public String read(String flag) throws JMException {
            if (values.isEmpty()) throw new InstanceNotFoundException("HotSpotDiagnostic");
            String value = values.get(flag);
            if (value == null) throw new IllegalArgumentException(flag);
            return value;
        }

        @Override
        public void write(String flag, String value) {
            if (!writable) throw new IllegalArgumentException(flag);
            written.add(value);
            values.put(flag, value);
        }
    }
}
