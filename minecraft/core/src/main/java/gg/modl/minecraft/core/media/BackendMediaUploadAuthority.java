package gg.modl.minecraft.core.media;

import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.util.HttpBodies;
import gg.modl.minecraft.core.util.UrlEncoding;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public final class BackendMediaUploadAuthority<R> implements MediaUploadAuthority<R> {
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int MAX_GRANT_BYTES = 64 * 1024;
    private static final long CONFIRMED = -1L;
    private static final String RETRY_AFTER = "Retry-After";
    private static final Pattern DELAY_SECONDS = Pattern.compile("\\d{1,9}");
    private static final long MIN_RETRY_MS = 1_000L;
    private static final long DEFAULT_RETRY_MS = 5_000L;
    private static final long MAX_RETRY_MS = 30_000L;
    private static final long CONFIRM_BUDGET_MS = 180_000L;

    private final BackendConnections connections;
    private final MediaUploadKind<R> kind;

    public BackendMediaUploadAuthority(BackendConnections connections, MediaUploadKind<R> kind) {
        this.connections = connections;
        this.kind = kind;
    }

    @Override
    public MediaUploadGrant requestUpload(R request) throws IOException {
        HttpURLConnection connection = open(kind.initPath());
        try {
            connection.setRequestProperty("Content-Type", kind.contentType());
            connection.setRequestProperty("Accept", kind.contentType());
            write(connection, kind.encode(request));
            int statusCode = connection.getResponseCode();
            connections.reportIfRefused(connection, statusCode);
            if (statusCode != HttpURLConnection.HTTP_OK) {
                throw new IOException("Init upload failed (HTTP " + statusCode + "): "
                        + HttpBodies.readQuietly(connection, statusCode));
            }
            return kind.parseGrant(readGrant(connection));
        } finally {
            connection.disconnect();
        }
    }

    @Override
    public void confirmUpload(MediaUploadGrant grant) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(CONFIRM_BUDGET_MS);
        IOException lastFailure = null;
        while (true) {
            long retryAfterMs;
            try {
                retryAfterMs = confirmOnce(grant);
            } catch (ConfirmRefusedException refused) {
                throw refused;
            } catch (IOException unreachable) {
                if (Thread.currentThread().isInterrupted()) throw unreachable;
                lastFailure = unreachable;
                retryAfterMs = DEFAULT_RETRY_MS;
            }
            if (retryAfterMs < 0) return;
            if (System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(retryAfterMs) > deadline) {
                throw new IOException("Confirm upload for " + kind.label() + " " + grant.getMediaId()
                        + " was still busy or unreachable after " + TimeUnit.MILLISECONDS.toSeconds(CONFIRM_BUDGET_MS)
                        + " seconds", lastFailure);
            }
            pause(retryAfterMs);
        }
    }

    private long confirmOnce(MediaUploadGrant grant) throws IOException {
        HttpURLConnection connection = open(kind.confirmPath(UrlEncoding.encode(grant.getMediaId())));
        try {
            write(connection, new byte[0]);
            int statusCode = connection.getResponseCode();
            connections.reportIfRefused(connection, statusCode);
            if (statusCode == HttpURLConnection.HTTP_OK) return CONFIRMED;
            String body = HttpBodies.readQuietly(connection, statusCode);
            if (statusCode == HttpURLConnection.HTTP_UNAVAILABLE) return retryAfterMs(connection.getHeaderField(RETRY_AFTER));
            throw new ConfirmRefusedException("Confirm upload failed (HTTP " + statusCode + ") for " + kind.label() + " "
                    + grant.getMediaId() + ": " + body);
        } finally {
            connection.disconnect();
        }
    }

    static long retryAfterMs(@Nullable String retryAfter) {
        if (retryAfter == null || !DELAY_SECONDS.matcher(retryAfter.trim()).matches()) return DEFAULT_RETRY_MS;
        long advised = TimeUnit.SECONDS.toMillis(Long.parseLong(retryAfter.trim()));
        return Math.max(MIN_RETRY_MS, Math.min(advised, MAX_RETRY_MS));
    }

    private void pause(long millis) throws IOException {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while waiting to confirm a " + kind.label() + " upload");
        }
    }

    private static byte[] readGrant(HttpURLConnection connection) throws IOException {
        try (InputStream input = connection.getInputStream()) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (body.size() + read > MAX_GRANT_BYTES) throw new IOException("The upload grant is too large");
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

    private static final class ConfirmRefusedException extends IOException {
        ConfirmRefusedException(String message) {
            super(message);
        }
    }
}
