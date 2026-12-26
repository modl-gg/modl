package gg.modl.backend.hostedimport.intake;

import gg.modl.backend.hostedimport.archive.ArchiveLimits;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.infrastructure.retry.RetryPause;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

@Slf4j
public final class LinkDownloader {
    private static final int MAX_ATTEMPTS = 10;
    private static final Duration FIRST_RETRY_DELAY = Duration.ofSeconds(2);
    private static final Duration MAX_RETRY_DELAY = Duration.ofSeconds(60);
    private static final long CHUNK = 8L * 1024 * 1024;
    private static final Duration STALL = Duration.ofSeconds(60);
    private static final int OK = 200;
    private static final int PARTIAL = 206;
    private static final int FORBIDDEN = 403;
    private static final int NOT_FOUND = 404;
    private static final int REQUEST_TIMEOUT = 408;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int SERVER_ERROR = 500;
    private static final int AFTER_SERVER_ERRORS = 600;

    private final ArchiveTransport transport;
    private final ImportArchiveFiles files;
    private final RetryPause retryPause;

    public LinkDownloader(ArchiveTransport transport, ImportArchiveFiles files, RetryPause retryPause) {
        this.transport = transport;
        this.files = files;
        this.retryPause = retryPause;
    }

    public long download(String importId, URI link, BooleanSupplier stopRequested, TransferProgress progress) {
        files.create(importId);
        long received = 0;
        long total = -1;
        String etag = null;
        int attemptsWithoutProgress = 0;
        ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "modl-hosted-import-watchdog");
            thread.setDaemon(true);
            return thread;
        });
        try {
            while (true) {
                long receivedBefore = received;
                @Nullable Exception failure = null;
                try {
                    ArchiveTransport.Response response = transport.get(link, received, etag);
                    try {
                        total = acceptedTotal(response, received, total);
                        if (files.shortfall(total - received) > 0) {
                            throw new ImportFailure(ImportReason.DISK_SPACE);
                        }
                        if (etag == null) {
                            etag = response.etag().orElse(null);
                        }
                        Attempt attempt = copy(importId, response.body(), received, total, watchdog, stopRequested, progress);
                        received = attempt.received();
                        failure = attempt.failure();
                        if (received == total) {
                            return total;
                        }
                    } finally {
                        close(response.body());
                    }
                } catch (IOException | UncheckedIOException e) {
                    failure = e;
                }
                if (stopRequested.getAsBoolean()) {
                    throw failed(ImportReason.CANCELLED, failure);
                }
                attemptsWithoutProgress = received > receivedBefore ? 0 : attemptsWithoutProgress + 1;
                if (attemptsWithoutProgress >= MAX_ATTEMPTS) {
                    throw failed(ImportReason.LINK_UNREACHABLE, failure);
                }
                log.debug("Retrying the archive download after an incomplete transfer");
                retryPause.pause(retryDelay(attemptsWithoutProgress), stopRequested);
                if (stopRequested.getAsBoolean()) {
                    throw new ImportFailure(ImportReason.CANCELLED);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ImportFailure(ImportReason.CANCELLED, e);
        } finally {
            watchdog.shutdownNow();
        }
    }

    private static ImportFailure failed(ImportReason reason, @Nullable Exception cause) {
        return cause == null ? new ImportFailure(reason) : new ImportFailure(reason, cause);
    }

    private static Duration retryDelay(int attemptsWithoutProgress) {
        int doublings = Math.min(Math.max(attemptsWithoutProgress - 1, 0), 30);
        Duration delay = FIRST_RETRY_DELAY.multipliedBy(1L << doublings);
        return delay.compareTo(MAX_RETRY_DELAY) > 0 ? MAX_RETRY_DELAY : delay;
    }

    private static long acceptedTotal(ArchiveTransport.Response response, long received, long knownTotal) throws IOException {
        int status = response.status();
        if (isTemporary(status)) {
            throw new IOException("The archive server answered with status " + status);
        }
        if (status >= 300 && status < 400) {
            throw new ImportFailure(ImportReason.LINK_REDIRECTED);
        }
        if (status == FORBIDDEN || status == NOT_FOUND) {
            throw new ImportFailure(ImportReason.LINK_EXPIRED);
        }
        boolean expected = received == 0 ? status == OK : status == PARTIAL;
        if (!expected || response.contentLength().isEmpty()) {
            throw new ImportFailure(ImportReason.LINK_BAD_RESPONSE);
        }
        long total = received + response.contentLength().getAsLong();
        if (total <= 0 || total > ArchiveLimits.MAX_ARCHIVE_BYTES || (knownTotal >= 0 && total != knownTotal)) {
            throw new ImportFailure(total > ArchiveLimits.MAX_ARCHIVE_BYTES ? ImportReason.ARCHIVE_TOO_LARGE : ImportReason.LINK_BAD_RESPONSE);
        }
        return total;
    }

    private static boolean isTemporary(int status) {
        return status == REQUEST_TIMEOUT || status == TOO_MANY_REQUESTS || (status >= SERVER_ERROR && status < AFTER_SERVER_ERRORS);
    }

    private Attempt copy(String importId, InputStream body, long received, long total, ScheduledExecutorService watchdog,
                         BooleanSupplier stopRequested, TransferProgress progress) {
        AtomicLong lastProgress = new AtomicLong(System.nanoTime());
        ScheduledFuture<?> stall = watchdog.scheduleAtFixedRate(() -> {
            if (stopRequested.getAsBoolean() || System.nanoTime() - lastProgress.get() > STALL.toNanos()) {
                close(body);
            }
        }, 1, 1, TimeUnit.SECONDS);
        long position = received;
        try {
            while (position < total) {
                if (stopRequested.getAsBoolean()) {
                    throw new ImportFailure(ImportReason.CANCELLED);
                }
                long chunk = Math.min(CHUNK, total - position);
                if (files.shortfall(chunk) > 0) {
                    throw new ImportFailure(ImportReason.DISK_SPACE);
                }
                long written = files.append(importId, position, new ProgressStream(body, lastProgress), chunk);
                if (written == 0) {
                    break;
                }
                position += written;
                progress.received(position, total);
            }
            return new Attempt(position, null);
        } catch (UncheckedIOException e) {
            return new Attempt(files.size(importId), e);
        } finally {
            stall.cancel(false);
        }
    }

    private record Attempt(long received, @Nullable Exception failure) {
    }

    private static void close(@Nullable InputStream body) {
        if (body == null) {
            return;
        }
        try {
            body.close();
        } catch (IOException e) {
            log.debug("Could not close the download body", e);
        }
    }

    @FunctionalInterface
    public interface TransferProgress {
        void received(long receivedBytes, long totalBytes);
    }

    private static final class ProgressStream extends InputStream {
        private final InputStream source;
        private final AtomicLong lastProgress;

        private ProgressStream(InputStream source, AtomicLong lastProgress) {
            this.source = source;
            this.lastProgress = lastProgress;
        }

        @Override
        public int read() throws IOException {
            int value = source.read();
            lastProgress.set(System.nanoTime());
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = source.read(buffer, offset, length);
            lastProgress.set(System.nanoTime());
            return read;
        }
    }
}
