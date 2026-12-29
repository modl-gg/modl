package gg.modl.minecraft.core.embedded;

import com.alessiodp.libby.download.TransferListener;
import gg.modl.minecraft.core.embedded.payload.DownloadProgress;
import gg.modl.minecraft.core.embedded.payload.Megabytes;
import gg.modl.minecraft.core.util.PluginLogger;

import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

final class ArchiveDownloadProgress implements TransferListener {
    private final PluginLogger logger;
    private final LongSupplier nanoClock;
    private final Runnable onProgress;
    private final BooleanSupplier cancelled;
    private final long totalBytes;
    private long lastReportNanos;

    ArchiveDownloadProgress(PluginLogger logger, LongSupplier nanoClock, Runnable onProgress, BooleanSupplier cancelled,
                            long totalBytes) {
        this.logger = logger;
        this.nanoClock = nanoClock;
        this.onProgress = onProgress;
        this.cancelled = cancelled;
        this.totalBytes = totalBytes;
        this.lastReportNanos = nanoClock.getAsLong();
    }

    @Override
    public void transferred(long attemptBytes) {
        if (cancelled.getAsBoolean()) throw new CancellationException("The built-in panel start was cancelled");
        onProgress.run();
        long now = nanoClock.getAsLong();
        if (now - lastReportNanos < DownloadProgress.REPORT_INTERVAL_NANOS) return;
        lastReportNanos = now;
        logger.info("Downloading the built-in panel: " + Megabytes.amount(attemptBytes) + " of " + Megabytes.of(totalBytes) + ".");
    }
}
