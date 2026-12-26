package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.PlayerNames;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.StringUtil;
import gg.modl.minecraft.core.util.Throwables;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;

final class BufferedLogChannel<T> {
    private final String kind;
    private final Supplier<List<T>> drainSource;
    private final Function<T, @Nullable String> usernameAccessor;
    private final Function<T, String> contentAccessor;
    private final Function<List<T>, CompletableFuture<Void>> submit;
    private final PluginLogger logger;
    private final int maxRebuffered;
    private final int maxBatchSize;
    private final List<T> pending = new ArrayList<>();
    private final AtomicBoolean uploadsFailing = new AtomicBoolean();
    private final AtomicBoolean overflowReported = new AtomicBoolean();

    BufferedLogChannel(String kind, Supplier<List<T>> drainSource, Function<T, @Nullable String> usernameAccessor,
                       Function<T, String> contentAccessor, Function<List<T>, CompletableFuture<Void>> submit,
                       PluginLogger logger, int maxRebuffered, int maxBatchSize) {
        this.kind = kind;
        this.drainSource = drainSource;
        this.usernameAccessor = usernameAccessor;
        this.contentAccessor = contentAccessor;
        this.submit = submit;
        this.logger = logger;
        this.maxRebuffered = maxRebuffered;
        this.maxBatchSize = maxBatchSize;
    }

    CompletableFuture<Void> flush() {
        try {
            return uploadDrainedEntries();
        } catch (Exception e) {
            logger.warning("Failed to collect " + kind + " logs for upload: " + e.getMessage());
            CompletableFuture<Void> failed = new CompletableFuture<>();
            failed.completeExceptionally(e);
            return failed;
        }
    }

    private CompletableFuture<Void> uploadDrainedEntries() {
        List<T> entries = sanitize(drain());
        if (entries.isEmpty()) return CompletableFuture.completedFuture(null);

        List<CompletableFuture<List<T>>> unsentChunks = new ArrayList<>();
        for (int start = 0; start < entries.size(); start += maxBatchSize) {
            unsentChunks.add(submitChunk(new ArrayList<>(
                    entries.subList(start, Math.min(entries.size(), start + maxBatchSize)))));
        }
        return CompletableFuture.allOf(unsentChunks.toArray(new CompletableFuture<?>[0]))
                .thenRun(() -> putBack(unsentChunks));
    }

    private CompletableFuture<List<T>> submitChunk(List<T> chunk) {
        return CompletableFuture.completedFuture(chunk)
                .thenCompose(submit)
                .handle((uploaded, failure) -> {
                    if (failure != null) return keptAfter(failure, chunk);
                    markUploadsRecovered();
                    return Collections.<T>emptyList();
                });
    }

    private List<T> sanitize(List<T> entries) {
        List<T> retained = new ArrayList<>(entries.size());
        for (T entry : entries) {
            if (entry != null && hasValidName(entry) && !StringUtil.isBlank(contentAccessor.apply(entry))) retained.add(entry);
        }
        return retained;
    }

    private boolean hasValidName(T entry) {
        String username = usernameAccessor.apply(entry);
        return username != null && PlayerNames.isValid(username);
    }

    private List<T> drain() {
        List<T> drained = drainSource.get();
        synchronized (pending) {
            if (pending.isEmpty()) return drained;
            List<T> combined = new ArrayList<>(pending);
            pending.clear();
            combined.addAll(drained);
            return combined;
        }
    }

    private void markUploadsRecovered() {
        uploadsFailing.set(false);
        overflowReported.set(false);
    }

    private List<T> keptAfter(Throwable failure, List<T> chunk) {
        Throwable cause = Throwables.rootCause(failure);
        String retried = "Failed to upload " + kind + " logs: " + cause.getMessage() + "; re-buffering";
        if (cause instanceof PanelUnavailableException || ApiFailures.isBackendRefusal(cause)) {
            logger.debug(retried);
            return chunk;
        }
        if (cause instanceof ApiClientException && !((ApiClientException) cause).isRateLimited()) {
            logger.warning("Dropped " + chunk.size() + " " + kind + " logs rejected by panel (HTTP "
                    + ((ApiClientException) cause).getStatusCode() + "): " + cause.getMessage());
            return Collections.emptyList();
        }
        reportOncePerOutage(uploadsFailing, retried);
        return chunk;
    }

    private void putBack(List<CompletableFuture<List<T>>> settledChunks) {
        List<T> unsent = new ArrayList<>();
        for (CompletableFuture<List<T>> chunk : settledChunks) unsent.addAll(chunk.join());
        if (unsent.isEmpty()) return;
        synchronized (pending) {
            pending.addAll(0, unsent);
            dropOldestOnOverflow();
        }
    }

    private void dropOldestOnOverflow() {
        int overflow = pending.size() - maxRebuffered;
        if (overflow > 0) {
            pending.subList(0, overflow).clear();
            reportOncePerOutage(overflowReported,
                    "Dropped " + overflow + " buffered " + kind + " logs (re-buffer cap " + maxRebuffered + " reached)");
        }
    }

    private void reportOncePerOutage(AtomicBoolean reported, String message) {
        if (reported.compareAndSet(false, true)) logger.warning(message);
        else logger.debug(message);
    }
}
