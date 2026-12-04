package gg.modl.minecraft.core.imports;

import gg.modl.minecraft.api.http.response.ImportStatusResponse;
import gg.modl.minecraft.core.imports.source.ImportSource;
import gg.modl.minecraft.core.imports.source.SourceException;
import gg.modl.minecraft.core.imports.source.SourceInventory;
import gg.modl.minecraft.core.imports.source.SourceReader;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

final class ImportPreview {
    private final ImportRuntime runtime;
    private final ImportSource source;
    private final PreviewedReader previewed;
    private final ImportSignal signal;
    private final AtomicBoolean pending = new AtomicBoolean(true);
    private volatile @Nullable SourceReader reader;

    ImportPreview(ImportRuntime runtime, ImportSource source, PreviewedReader previewed) {
        this.runtime = runtime;
        this.source = source;
        this.previewed = previewed;
        this.signal = new ImportSignal(runtime.getLifecycle(), this::stopReaderLater);
    }

    boolean cancel() {
        if (!pending.compareAndSet(true, false)) return false;
        signal.set();
        return true;
    }

    void stop() {
        pending.set(false);
        signal.set();
    }

    void show(Runnable ready) {
        try {
            showFrom(ImportSourceAccess.open(source), ready);
        } finally {
            pending.set(false);
        }
    }

    private void showFrom(SourceReader opened, Runnable ready) {
        reader = opened;
        boolean kept = false;
        try {
            if (signal.isSet()) throw ImportFailure.cancelled();
            SourceInventory inventory = inventoryOf(opened);
            if (inventory.isEmpty()) {
                settle();
                runtime.getReporter().say(source, "import.nothing_to_import");
                return;
            }
            ImportStatusResponse status = runtime.getCalls().once(api -> api.getImportStatus(), signal);
            if (ImportJobs.isActive(status.getJob())) {
                settle();
                runtime.getReporter().alreadyRunning(status.getJob());
                return;
            }
            if (!status.isSetupReady()) {
                settle();
                runtime.getReporter().say(source, "import.setup_required");
                return;
            }
            long cutoff = runtime.getClock().getAsLong() - Duration.ofDays(status.getIpHistoryDays()).toMillis();
            long oldEntries = historyEntriesBefore(opened, cutoff);
            settle();
            reader = null;
            previewed.keep(source.id(), opened);
            kept = true;
            ready.run();
            runtime.getReporter().preview(source, inventory, oldEntries, status);
        } finally {
            reader = null;
            if (!kept) opened.close();
        }
    }

    private SourceInventory inventoryOf(SourceReader opened) {
        try {
            return opened.inventory();
        } catch (SourceException | RuntimeException failure) {
            throw ImportFailure.readingSource(signal, failure);
        }
    }

    private long historyEntriesBefore(SourceReader opened, long cutoff) {
        try {
            return opened.historyEntriesBefore(cutoff);
        } catch (SourceException | RuntimeException failure) {
            throw ImportFailure.readingSource(signal, failure);
        }
    }

    private void settle() {
        if (!pending.compareAndSet(true, false) || signal.isSet()) throw ImportFailure.cancelled();
    }

    private void stopReaderLater() {
        try {
            runtime.getMonitor().execute(this::stopReader);
        } catch (RejectedExecutionException stopped) {
            runtime.getLogger().debug("The import monitor has already stopped");
        }
    }

    private void stopReader() {
        SourceReader running = reader;
        if (running == null) return;
        try {
            running.cancelRunning();
        } catch (RuntimeException failure) {
            runtime.getLogger().debug("The import preview query could not be cancelled: " + failure);
        }
    }
}
