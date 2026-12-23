package gg.modl.minecraft.features.reporter;

import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.replay.BackendReplayUploadAuthority;
import gg.modl.minecraft.core.replay.ReplayUploadAuthority;
import gg.modl.minecraft.core.replay.ReplayUploadGrant;
import gg.modl.minecraft.core.replay.ReplayUploadRequest;
import gg.modl.minecraft.core.util.HttpBodies;
import gg.modl.minecraft.replay.format.ReplayLimits;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class ModlBackendReplayUploader implements AutoCloseable {
    private static final String USER_AGENT = "modl-minecraft";
    private static final int CONNECT_TIMEOUT_MS = (int) Duration.ofSeconds(10).toMillis();
    private static final int UPLOAD_READ_TIMEOUT_MS = (int) Duration.ofMinutes(5).toMillis();
    static final int MAX_PENDING_UPLOADS = 8;

    private final ReplayUploadAuthority authority;
    private final BackendConnections connections;
    private final ExecutorService uploadExecutor;
    private final boolean ownsUploadExecutor;
    private final Object admission = new Object();
    private boolean accepting = true;
    private final AtomicBoolean abandoned = new AtomicBoolean(false);
    private final AtomicLong nextUploadId = new AtomicLong();
    private final Map<Long, CompletableFuture<String>> pendingUploads = new ConcurrentHashMap<>();
    private final Set<HttpURLConnection> openStorageUploads = ConcurrentHashMap.newKeySet();

    private ModlBackendReplayUploader(BackendConnections connections, ExecutorService uploadExecutor,
                                      boolean ownsUploadExecutor) {
        this.authority = new BackendReplayUploadAuthority(connections);
        this.connections = connections;
        this.uploadExecutor = uploadExecutor;
        this.ownsUploadExecutor = ownsUploadExecutor;
    }

    public static ModlBackendReplayUploader direct(BackendConnections connections) {
        return new ModlBackendReplayUploader(connections, createUploadExecutor(), true);
    }

    static ModlBackendReplayUploader direct(BackendConnections connections, ExecutorService uploadExecutor) {
        return new ModlBackendReplayUploader(connections, uploadExecutor, false);
    }

    public CompletableFuture<String> uploadAsync(File replayFile, String mcVersion) {
        return uploadAsync(replayFile, mcVersion, null, null);
    }

    public CompletableFuture<String> uploadAsync(File replayFile, String mcVersion, @Nullable UUID targetUuid,
                                                @Nullable String targetName) {
        CompletableFuture<String> future = new CompletableFuture<>();
        long size = replayFile.length();
        if (size > ReplayLimits.MAX_COMPRESSED_BYTES) {
            future.completeExceptionally(new ReplayFileTooLargeException(size, ReplayLimits.MAX_COMPRESSED_BYTES));
            return future;
        }
        Long uploadId = nextUploadId.incrementAndGet();
        Runnable uploadTask = () -> {
            ReplayUploadGrant grant = null;
            try {
                throwIfAbandoned();
                grant = authority.requestUpload(new ReplayUploadRequest(mcVersion, size, targetUuid, targetName));
                throwIfAbandoned();
                uploadToStorage(replayFile, grant);
                throwIfAbandoned();
                authority.confirmUpload(grant);
                if (!future.complete(grant.getReplayId())) abandonQuietly(grant);
            } catch (Exception e) {
                future.completeExceptionally(new RuntimeException("Replay upload failed: " + e.getMessage(), e));
                abandonQuietly(grant);
            } finally {
                pendingUploads.remove(uploadId);
            }
        };

        RejectedExecutionException refusal = admit(uploadId, future, uploadTask);
        if (refusal != null) {
            pendingUploads.remove(uploadId);
            future.completeExceptionally(refusal);
        }
        return future;
    }

    private @Nullable RejectedExecutionException admit(Long uploadId, CompletableFuture<String> future,
                                                       Runnable uploadTask) {
        synchronized (admission) {
            if (!accepting) return closedException();
            pendingUploads.put(uploadId, future);
            if (pendingUploads.size() > MAX_PENDING_UPLOADS) {
                return new RejectedExecutionException("Too many replay uploads are waiting");
            }
            try {
                uploadExecutor.execute(uploadTask);
                return null;
            } catch (RejectedExecutionException shutDown) {
                return closedException();
            }
        }
    }

    @Override
    public void close() {
        synchronized (admission) {
            accepting = false;
        }
        if (ownsUploadExecutor) uploadExecutor.shutdown();
    }

    public void awaitClosed(long timeout, TimeUnit unit) {
        close();
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        for (CompletableFuture<String> pending : new ArrayList<>(pendingUploads.values())) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0 || !awaitSettled(pending, remaining)) break;
        }
        if (pendingUploads.values().stream().allMatch(CompletableFuture::isDone)) return;
        abandoned.set(true);
        openStorageUploads.forEach(HttpURLConnection::disconnect);
        if (ownsUploadExecutor) uploadExecutor.shutdownNow();
        RejectedExecutionException exception = closedException();
        pendingUploads.values().forEach(future -> future.completeExceptionally(exception));
    }

    private static boolean awaitSettled(CompletableFuture<String> upload, long nanos) {
        try {
            upload.get(nanos, TimeUnit.NANOSECONDS);
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | CancellationException failed) {
            return true;
        } catch (TimeoutException late) {
            return false;
        }
    }

    private void uploadToStorage(File file, ReplayUploadGrant grant) throws IOException {
        URL uploadUrl = new URL(connections.endpoint().resolveReference(grant.getUploadUrl()));
        HttpURLConnection connection = (HttpURLConnection) uploadUrl.openConnection();
        openStorageUploads.add(connection);
        try {
            connection.setRequestMethod(grant.getMethod());
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(UPLOAD_READ_TIMEOUT_MS);
            connection.setFixedLengthStreamingMode(file.length());
            connection.setDoOutput(true);

            if (!applySignedHeaders(connection, grant.getRequiredHeaders())) {
                connection.setRequestProperty("Content-Type", "application/octet-stream");
            }
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.connect();
            throwIfAbandoned();

            try (OutputStream os = connection.getOutputStream()) {
                Files.copy(file.toPath(), os);
            }

            int statusCode = connection.getResponseCode();
            if (statusCode < 200 || statusCode >= 300) {
                throw new IOException("Storage upload failed (HTTP " + statusCode + "): "
                        + HttpBodies.readQuietly(connection, statusCode));
            }
        } finally {
            openStorageUploads.remove(connection);
            connection.disconnect();
        }
    }

    private static boolean applySignedHeaders(HttpURLConnection connection, Map<String, String> signedHeaders) {
        boolean contentTypeSupplied = false;
        for (Map.Entry<String, String> header : signedHeaders.entrySet()) {
            String name = header.getKey();
            String value = header.getValue();
            if (name == null || value == null || value.trim().isEmpty() || "Content-Length".equalsIgnoreCase(name)) {
                continue;
            }
            if ("Content-Type".equalsIgnoreCase(name)) contentTypeSupplied = true;
            connection.setRequestProperty(name, value);
        }
        return contentTypeSupplied;
    }

    private void abandonQuietly(@Nullable ReplayUploadGrant grant) {
        if (grant == null || abandoned.get()) return;
        try {
            authority.abandonUpload(grant);
        } catch (RuntimeException ignored) {
        }
    }

    private void throwIfAbandoned() {
        if (abandoned.get()) throw closedException();
    }

    private static RejectedExecutionException closedException() {
        return new RejectedExecutionException("Replay uploader is closed");
    }

    private static ExecutorService createUploadExecutor() {
        return Executors.newSingleThreadExecutor(new ThreadFactory() {
            private final AtomicInteger nextId = new AtomicInteger(1);

            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "modl-replay-upload-" + nextId.getAndIncrement());
                thread.setDaemon(true);
                return thread;
            }
        });
    }
}
