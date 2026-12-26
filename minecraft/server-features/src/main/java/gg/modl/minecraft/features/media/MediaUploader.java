package gg.modl.minecraft.features.media;

import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.media.BackendMediaUploadAuthority;
import gg.modl.minecraft.core.media.MediaUploadAuthority;
import gg.modl.minecraft.core.media.MediaUploadGrant;
import gg.modl.minecraft.core.media.MediaUploadKind;
import gg.modl.minecraft.core.util.HttpBodies;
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
import java.util.function.Consumer;

public final class MediaUploader<R> implements AutoCloseable {
    private static final String USER_AGENT = "modl-minecraft";
    private static final int CONNECT_TIMEOUT_MS = (int) Duration.ofSeconds(10).toMillis();
    private static final int UPLOAD_READ_TIMEOUT_MS = (int) Duration.ofMinutes(5).toMillis();
    public static final int MAX_PENDING_UPLOADS = 8;

    private final MediaUploadAuthority<R> authority;
    private final String label;
    private final BackendConnections connections;
    private final ExecutorService uploadExecutor;
    private final ExecutorService confirmExecutor;
    private final boolean ownsUploadExecutor;
    private final Object admission = new Object();
    private boolean accepting = true;
    private final AtomicBoolean abandoned = new AtomicBoolean(false);
    private final AtomicLong nextUploadId = new AtomicLong();
    private final Map<Long, CompletableFuture<String>> pendingUploads = new ConcurrentHashMap<>();
    private final Set<HttpURLConnection> openStorageUploads = ConcurrentHashMap.newKeySet();

    private MediaUploader(BackendConnections connections, MediaUploadKind<R> kind, ExecutorService uploadExecutor,
                          ExecutorService confirmExecutor, boolean ownsUploadExecutor) {
        this.authority = new BackendMediaUploadAuthority<>(connections, kind, abandoned::get);
        this.label = kind.label();
        this.connections = connections;
        this.uploadExecutor = uploadExecutor;
        this.confirmExecutor = confirmExecutor;
        this.ownsUploadExecutor = ownsUploadExecutor;
    }

    public static <R> MediaUploader<R> direct(BackendConnections connections, MediaUploadKind<R> kind, String threadName) {
        return new MediaUploader<>(connections, kind, createUploadExecutor(threadName),
                createUploadExecutor(threadName + "-confirm"), true);
    }

    public static <R> MediaUploader<R> direct(BackendConnections connections, MediaUploadKind<R> kind,
                                              ExecutorService uploadExecutor) {
        return new MediaUploader<>(connections, kind, uploadExecutor, uploadExecutor, false);
    }

    public CompletableFuture<String> upload(File file, R request) {
        return upload(file, request, mediaId -> { });
    }

    public CompletableFuture<String> upload(File file, R request, Consumer<String> granted) {
        CompletableFuture<String> future = new CompletableFuture<>();
        Long uploadId = nextUploadId.incrementAndGet();
        Runnable uploadTask = () -> {
            try {
                throwIfAbandoned();
                MediaUploadGrant grant = authority.requestUpload(request);
                granted.accept(grant.getMediaId());
                throwIfAbandoned();
                uploadToStorage(file, grant);
                throwIfAbandoned();
                confirmLater(grant, future, uploadId);
            } catch (Exception e) {
                failed(future, uploadId, e);
            } catch (Error e) {
                failed(future, uploadId, e);
                throw e;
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
                return new RejectedExecutionException("Too many " + label + " uploads are waiting");
            }
            try {
                uploadExecutor.execute(uploadTask);
                return null;
            } catch (RejectedExecutionException shutDown) {
                return closedException();
            }
        }
    }

    private void confirmLater(MediaUploadGrant grant, CompletableFuture<String> future, Long uploadId) {
        Runnable confirm = () -> {
            try {
                throwIfAbandoned();
                authority.confirmUpload(grant);
                future.complete(grant.getMediaId());
                pendingUploads.remove(uploadId);
            } catch (Exception e) {
                failed(future, uploadId, e);
            } catch (Error e) {
                failed(future, uploadId, e);
                throw e;
            }
        };
        try {
            confirmExecutor.execute(confirm);
        } catch (RejectedExecutionException closing) {
            confirm.run();
        }
    }

    private void failed(CompletableFuture<String> future, Long uploadId, Throwable cause) {
        future.completeExceptionally(new RuntimeException(capitalized(label) + " upload failed: " + cause.getMessage(), cause));
        pendingUploads.remove(uploadId);
    }

    @Override
    public void close() {
        synchronized (admission) {
            accepting = false;
        }
        if (!ownsUploadExecutor) return;
        uploadExecutor.shutdown();
        confirmExecutor.shutdown();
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
        if (ownsUploadExecutor) {
            uploadExecutor.shutdownNow();
            confirmExecutor.shutdownNow();
        }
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

    private void uploadToStorage(File file, MediaUploadGrant grant) throws IOException {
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

    private void throwIfAbandoned() {
        if (abandoned.get()) throw closedException();
    }

    private RejectedExecutionException closedException() {
        return new RejectedExecutionException(capitalized(label) + " uploader is closed");
    }

    private static String capitalized(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static ExecutorService createUploadExecutor(String threadName) {
        return Executors.newSingleThreadExecutor(new ThreadFactory() {
            private final AtomicInteger nextId = new AtomicInteger(1);

            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, threadName + "-" + nextId.getAndIncrement());
                thread.setDaemon(true);
                return thread;
            }
        });
    }
}
