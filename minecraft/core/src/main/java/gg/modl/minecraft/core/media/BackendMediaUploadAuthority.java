package gg.modl.minecraft.core.media;

import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.util.HttpBodies;
import gg.modl.minecraft.core.util.TemporaryStatus;
import gg.modl.minecraft.core.util.UrlEncoding;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

public final class BackendMediaUploadAuthority<R> implements MediaUploadAuthority<R> {
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int MAX_GRANT_BYTES = 64 * 1024;
    private static final String RETRY_AFTER = "Retry-After";
    private static final Pattern DELAY_SECONDS = Pattern.compile("\\d{1,9}");
    private static final long MIN_RETRY_MS = 1_000L;
    private static final long DEFAULT_RETRY_MS = 5_000L;
    private static final long MAX_RETRY_MS = 30_000L;
    private static final long GRANT_BUDGET_MS = 30_000L;
    private static final long CONFIRM_BUDGET_MS = 180_000L;

    private final BackendConnections connections;
    private final MediaUploadKind<R> kind;
    private final BooleanSupplier abandoned;
    private final LongSupplier nanoClock;
    private final Pause pause;

    public BackendMediaUploadAuthority(BackendConnections connections, MediaUploadKind<R> kind, BooleanSupplier abandoned) {
        this(connections, kind, abandoned, System::nanoTime, Thread::sleep);
    }

    BackendMediaUploadAuthority(BackendConnections connections, MediaUploadKind<R> kind, BooleanSupplier abandoned,
                                LongSupplier nanoClock, Pause pause) {
        this.connections = connections;
        this.kind = kind;
        this.abandoned = abandoned;
        this.nanoClock = nanoClock;
        this.pause = pause;
    }

    @Override
    public MediaUploadGrant requestUpload(R request) throws IOException {
        byte[] body = kind.encode(request);
        return kind.parseGrant(retrying("Init upload for a " + kind.label(), GRANT_BUDGET_MS, () -> grantOnce(body)));
    }

    @Override
    public void confirmUpload(MediaUploadGrant grant) throws IOException {
        retrying("Confirm upload for " + kind.label() + " " + grant.getMediaId(), CONFIRM_BUDGET_MS, () -> confirmOnce(grant));
    }

    private <T> T retrying(String action, long budgetMs, Attempt<T> attempt) throws IOException {
        long startedAt = nanoClock.getAsLong();
        while (true) {
            if (abandoned.getAsBoolean()) throw new InterruptedIOException(action + " was abandoned");
            IOException failure;
            long retryAfterMs = DEFAULT_RETRY_MS;
            try {
                return attempt.run();
            } catch (RefusedException refused) {
                throw refused;
            } catch (BusyException busy) {
                failure = busy;
                retryAfterMs = busy.retryAfterMs;
            } catch (IOException unreachable) {
                failure = unreachable;
            }
            if (Thread.currentThread().isInterrupted()) throw failure;
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(nanoClock.getAsLong() - startedAt);
            if (elapsedMs + retryAfterMs > budgetMs) {
                throw new IOException(action + " was still busy or unreachable after " + TimeUnit.MILLISECONDS.toSeconds(budgetMs)
                        + " seconds: " + failure.getMessage(), failure);
            }
            pause(action, retryAfterMs);
        }
    }

    private byte[] grantOnce(byte[] request) throws IOException {
        HttpURLConnection connection = open(kind.initPath());
        try {
            connection.setRequestProperty("Content-Type", kind.contentType());
            connection.setRequestProperty("Accept", kind.contentType());
            write(connection, request);
            requireOk(connection, "Init upload failed", "");
            return readGrant(connection);
        } finally {
            connection.disconnect();
        }
    }

    private String confirmOnce(MediaUploadGrant grant) throws IOException {
        HttpURLConnection connection = open(kind.confirmPath(UrlEncoding.encode(grant.getMediaId())));
        try {
            write(connection, new byte[0]);
            requireOk(connection, "Confirm upload failed", " for " + kind.label() + " " + grant.getMediaId());
            return grant.getMediaId();
        } finally {
            connection.disconnect();
        }
    }

    private void requireOk(HttpURLConnection connection, String failure, String subject) throws IOException {
        int statusCode = connection.getResponseCode();
        connections.answered(connection);
        connections.reportIfRefused(connection, statusCode);
        if (statusCode == HttpURLConnection.HTTP_OK) return;
        String message = failure + " (HTTP " + statusCode + ")" + subject + ": " + HttpBodies.readQuietly(connection, statusCode);
        if (TemporaryStatus.isTemporary(statusCode)) {
            throw new BusyException(message, retryAfterMs(connection.getHeaderField(RETRY_AFTER)));
        }
        throw new RefusedException(message);
    }

    static long retryAfterMs(@Nullable String retryAfter) {
        if (retryAfter == null || !DELAY_SECONDS.matcher(retryAfter.trim()).matches()) return DEFAULT_RETRY_MS;
        long advised = TimeUnit.SECONDS.toMillis(Long.parseLong(retryAfter.trim()));
        return Math.max(MIN_RETRY_MS, Math.min(advised, MAX_RETRY_MS));
    }

    private void pause(String action, long millis) throws IOException {
        try {
            pause.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException(action + " was interrupted while it waited to try again");
        }
    }

    private static byte[] readGrant(HttpURLConnection connection) throws IOException {
        try (InputStream input = connection.getInputStream()) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (body.size() + read > MAX_GRANT_BYTES) throw new RefusedException("The upload grant is too large");
                body.write(buffer, 0, read);
            }
            return body.toByteArray();
        }
    }

    private HttpURLConnection open(String path) throws IOException {
        HttpURLConnection connection = connections.open(path);
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setDoOutput(true);
        return connection;
    }

    private static void write(HttpURLConnection connection, byte[] body) throws IOException {
        try (OutputStream output = connection.getOutputStream()) {
            output.write(body);
        }
    }

    @FunctionalInterface
    interface Pause {
        void sleep(long millis) throws InterruptedException;
    }

    @FunctionalInterface
    private interface Attempt<T> {
        T run() throws IOException;
    }

    private static final class RefusedException extends IOException {
        private RefusedException(String message) {
            super(message);
        }
    }

    private static final class BusyException extends IOException {
        private final long retryAfterMs;

        private BusyException(String message, long retryAfterMs) {
            super(message);
            this.retryAfterMs = retryAfterMs;
        }
    }
}
