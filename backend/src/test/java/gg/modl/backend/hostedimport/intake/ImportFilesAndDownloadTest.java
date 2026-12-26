package gg.modl.backend.hostedimport.intake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.infrastructure.disk.DiskSpaceFloor;
import gg.modl.backend.infrastructure.net.PublicAddressResolver;
import gg.modl.backend.infrastructure.retry.RetryPause;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImportFilesAndDownloadTest {
    private static final String ID = "aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11";
    private static final URI LINK = URI.create("https://bucket.s3.us-east-005.backblazeb2.com/a.zip?X-Amz-Signature=abc");

    @TempDir
    Path directory;

    @Test
    void archiveFilesAreReadableOnlyByTheOwner() throws Exception {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), DiskSpaceFloor.DEFAULT);
        files.create(ID);
        if (Files.getFileStore(directory).supportsFileAttributeView("posix")) {
            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(files.pathOf(ID)))).isEqualTo("rw-------");
            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(directory.resolve("imports")))).isEqualTo("rwx------");
        }
    }

    @Test
    void chunksAppendAtTheCommittedOffsetAndOverwriteAnUncommittedTail() {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        files.create(ID);
        files.append(ID, 0, stream("abc"), 3);
        files.append(ID, 2, stream("XY"), 2);
        assertThat(files.size(ID)).isEqualTo(4);
        assertThatThrownBy(() -> files.append(ID, 10, stream("z"), 1)).isInstanceOf(ImportFailure.class);
    }

    @Test
    void theDownloadStopsBeforeWritingWhenTheDiskFloorWouldBeCrossed() {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(Long.MAX_VALUE / 2, 0));
        LinkDownloader downloader = new LinkDownloader(
            (uri, from, etag) -> new ArchiveTransport.Response(200, OptionalLong.of(5), Optional.empty(), stream("12345")), files,
            RetryPause.sleeping());
        assertReason(() -> downloader.download(ID, LINK, () -> false, (done, total) -> { }), ImportReason.DISK_SPACE);
    }

    @Test
    void redirectsAndExpiredLinksAreReportedByCode() {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        LinkDownloader redirected = new LinkDownloader(
            (uri, from, etag) -> new ArchiveTransport.Response(302, OptionalLong.empty(), Optional.empty(), stream("")), files,
            RetryPause.sleeping());
        LinkDownloader expired = new LinkDownloader(
            (uri, from, etag) -> new ArchiveTransport.Response(403, OptionalLong.empty(), Optional.empty(), stream("")), files,
            RetryPause.sleeping());
        assertReason(() -> redirected.download(ID, LINK, () -> false, (done, total) -> { }), ImportReason.LINK_REDIRECTED);
        assertReason(() -> expired.download(ID, LINK, () -> false, (done, total) -> { }), ImportReason.LINK_EXPIRED);
    }

    @Test
    void aCompleteDownloadIsStored() {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        LinkDownloader downloader = new LinkDownloader(
            (uri, from, etag) -> new ArchiveTransport.Response(200, OptionalLong.of(5), Optional.of("\"e\""), stream("12345")), files,
            RetryPause.sleeping());
        assertThat(downloader.download(ID, LINK, () -> false, (done, total) -> { })).isEqualTo(5);
        assertThat(files.size(ID)).isEqualTo(5);
    }

    @Test
    void attemptsThatMakeProgressDoNotUseUpTheRetryBudget() throws Exception {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        byte[] content = "abcdefgh".getBytes(StandardCharsets.UTF_8);
        AtomicInteger calls = new AtomicInteger();
        List<Duration> pauses = new ArrayList<>();
        LinkDownloader downloader = new LinkDownloader((uri, from, etag) -> {
            calls.incrementAndGet();
            return new ArchiveTransport.Response(from == 0 ? 200 : 206, OptionalLong.of(content.length - from), Optional.empty(),
                new ByteArrayInputStream(content, (int) from, 1));
        }, files, (delay, stop) -> pauses.add(delay));

        assertThat(downloader.download(ID, LINK, () -> false, (done, total) -> { })).isEqualTo(content.length);
        assertThat(Files.readAllBytes(files.pathOf(ID))).isEqualTo(content);
        assertThat(calls.get()).isEqualTo(content.length);
        assertThat(pauses).hasSize(content.length - 1).containsOnly(Duration.ofSeconds(2));
    }

    @Test
    void aTransferErrorAfterACommittedChunkKeepsItsBytesAndResetsTheRetryBudget() throws Exception {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        int chunk = 8 * 1024 * 1024;
        byte[] content = new byte[chunk + 3];
        Arrays.fill(content, (byte) 7);
        AtomicInteger calls = new AtomicInteger();
        List<Long> offsets = new ArrayList<>();
        LinkDownloader downloader = new LinkDownloader((uri, from, etag) -> {
            int call = calls.incrementAndGet();
            offsets.add(from);
            if (call == 1) {
                return new ArchiveTransport.Response(200, OptionalLong.of(content.length), Optional.empty(), failingAfter(content, chunk));
            }
            if (call < 11) {
                throw new IOException("Connection refused");
            }
            return new ArchiveTransport.Response(206, OptionalLong.of(content.length - from), Optional.empty(),
                new ByteArrayInputStream(content, (int) from, content.length - (int) from));
        }, files, (delay, stop) -> { });

        assertThat(downloader.download(ID, LINK, () -> false, (done, total) -> { })).isEqualTo(content.length);
        assertThat(calls.get()).isEqualTo(11);
        assertThat(offsets.subList(1, offsets.size())).containsOnly((long) chunk);
        assertThat(Files.readAllBytes(files.pathOf(ID))).isEqualTo(content);
    }

    @Test
    void aDiskCheckErrorClosesTheResponseBodyBeforeTheRetry() {
        AtomicInteger diskChecks = new AtomicInteger();
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0)) {
            @Override
            public long shortfall(long incomingBytes) {
                if (diskChecks.getAndIncrement() == 0) {
                    throw new UncheckedIOException(new IOException("File store unavailable"));
                }
                return super.shortfall(incomingBytes);
            }
        };
        List<AtomicBoolean> closed = new ArrayList<>();
        LinkDownloader downloader = new LinkDownloader((uri, from, etag) -> {
            AtomicBoolean bodyClosed = new AtomicBoolean();
            closed.add(bodyClosed);
            return new ArchiveTransport.Response(200, OptionalLong.of(5), Optional.empty(), closeRecording("12345", bodyClosed));
        }, files, (delay, stop) -> { });

        assertThat(downloader.download(ID, LINK, () -> false, (done, total) -> { })).isEqualTo(5);
        assertThat(closed).hasSize(2).allMatch(AtomicBoolean::get);
    }

    @Test
    void theAvailableBytesStayAboveTheDiskFloor() {
        ImportArchiveFiles unbounded = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        ImportArchiveFiles crowded = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(Long.MAX_VALUE / 2, 0));

        assertThat(unbounded.availableBytes()).isPositive();
        assertThat(crowded.availableBytes()).isZero();
    }

    @Test
    void attemptsWithoutProgressFailAfterTenTriesWithAGrowingPause() {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        AtomicInteger calls = new AtomicInteger();
        List<Duration> pauses = new ArrayList<>();
        LinkDownloader downloader = new LinkDownloader((uri, from, etag) -> {
            calls.incrementAndGet();
            throw new IOException("Connection refused");
        }, files, (delay, stop) -> pauses.add(delay));

        assertReason(() -> downloader.download(ID, LINK, () -> false, (done, total) -> { }), ImportReason.LINK_UNREACHABLE);
        assertThat(calls.get()).isEqualTo(10);
        assertThat(pauses).extracting(Duration::toSeconds).containsExactly(2L, 4L, 8L, 16L, 32L, 60L, 60L, 60L, 60L);
    }

    @Test
    void aTemporaryAnswerIsTriedAgainFromTheReceivedByte() throws Exception {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        byte[] content = "abcdefgh".getBytes(StandardCharsets.UTF_8);
        List<Long> offsets = new ArrayList<>();
        List<AtomicBoolean> refusals = new ArrayList<>();
        LinkDownloader downloader = new LinkDownloader((uri, from, etag) -> {
            offsets.add(from);
            return switch (offsets.size()) {
                case 1 -> new ArchiveTransport.Response(200, OptionalLong.of(content.length), Optional.empty(),
                    new ByteArrayInputStream(content, 0, 3));
                case 2 -> refusal(503, refusals);
                case 3 -> refusal(429, refusals);
                case 4 -> refusal(408, refusals);
                default -> new ArchiveTransport.Response(206, OptionalLong.of(content.length - from), Optional.empty(),
                    new ByteArrayInputStream(content, (int) from, content.length));
            };
        }, files, (delay, stop) -> { });

        assertThat(downloader.download(ID, LINK, () -> false, (done, total) -> { })).isEqualTo(content.length);
        assertThat(offsets).containsExactly(0L, 3L, 3L, 3L, 3L);
        assertThat(refusals).hasSize(3).allMatch(AtomicBoolean::get);
        assertThat(Files.readAllBytes(files.pathOf(ID))).isEqualTo(content);
    }

    @Test
    void aServerThatNeverRecoversIsUnreachableAndAMissingFileEndsAtOnce() {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        List<AtomicBoolean> refusals = new ArrayList<>();
        LinkDownloader failing = new LinkDownloader((uri, from, etag) -> refusal(500, refusals), files, (delay, stop) -> { });
        LinkDownloader missing = new LinkDownloader((uri, from, etag) -> refusal(404, refusals), files, (delay, stop) -> { });

        assertReason(() -> failing.download(ID, LINK, () -> false, (done, total) -> { }), ImportReason.LINK_UNREACHABLE);
        assertThat(refusals).hasSize(10);
        assertReason(() -> missing.download(ID, LINK, () -> false, (done, total) -> { }), ImportReason.LINK_EXPIRED);
        assertThat(refusals).hasSize(11);
    }

    @Test
    void aBodyThatBreaksInsideAChunkGoesOnAtTheReceivedByte() throws Exception {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        byte[] content = "abcdefgh".getBytes(StandardCharsets.UTF_8);
        List<Long> offsets = new ArrayList<>();
        LinkDownloader downloader = new LinkDownloader((uri, from, etag) -> {
            offsets.add(from);
            return from == 0
                ? new ArchiveTransport.Response(200, OptionalLong.of(content.length), Optional.empty(), failingAfter(content, 5))
                : new ArchiveTransport.Response(206, OptionalLong.of(content.length - from), Optional.empty(),
                    new ByteArrayInputStream(content, (int) from, content.length));
        }, files, (delay, stop) -> { });

        assertThat(downloader.download(ID, LINK, () -> false, (done, total) -> { })).isEqualTo(content.length);
        assertThat(offsets).containsExactly(0L, 5L);
        assertThat(Files.readAllBytes(files.pathOf(ID))).isEqualTo(content);
    }

    @Test
    void onlyAFileThatIsGoneCountsAsMissing() throws Exception {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        assertReason(() -> files.size(ID), ImportReason.ARCHIVE_MISSING);
        assertReason(() -> files.sha256(ID, () -> false), ImportReason.ARCHIVE_MISSING);
        assertReason(() -> files.append(ID, 0, stream("a"), 1), ImportReason.ARCHIVE_MISSING);

        Files.createDirectories(files.pathOf(ID));

        assertReason(() -> files.sha256(ID, () -> false), ImportReason.ARCHIVE_DAMAGED);
    }

    @Test
    void anArchiveThatCannotBeDeletedIsLeftForTheNextSweep() throws Exception {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        Files.createDirectories(files.pathOf(ID).resolve("busy"));

        files.delete(ID);

        assertThat(files.archives()).containsExactly(ID);
    }

    @Test
    void aStopDuringTheRetryPauseCancelsTheDownload() {
        ImportArchiveFiles files = new ImportArchiveFiles(directory.resolve("imports"), new DiskSpaceFloor(0, 0));
        AtomicBoolean stop = new AtomicBoolean();
        AtomicInteger calls = new AtomicInteger();
        LinkDownloader downloader = new LinkDownloader((uri, from, etag) -> {
            calls.incrementAndGet();
            throw new IOException("Connection refused");
        }, files, (delay, stopRequested) -> stop.set(true));

        assertReason(() -> downloader.download(ID, LINK, stop::get, (done, total) -> { }), ImportReason.CANCELLED);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void theSleepingPauseReturnsEarlyWhenAStopIsRequested() throws Exception {
        long started = System.nanoTime();
        RetryPause.sleeping().pause(Duration.ofMinutes(1), () -> true);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void theLinkPolicyAcceptsOnlySignedHttpsBackblazeLinks() {
        LinkPolicy policy = new LinkPolicy();
        String good = "https://modl-exports.s3.us-east-005.backblazeb2.com/a.zip?X-Amz-Signature=abc";

        assertThat(policy.check(good)).isPresent();
        assertThat(policy.check("http://modl-exports.s3.us-east-005.backblazeb2.com/a.zip?X-Amz-Signature=abc")).isEmpty();
        assertThat(policy.check("https://modl-exports.s3.us-east-005.backblazeb2.com.evil.com/a.zip?X-Amz-Signature=abc")).isEmpty();
        assertThat(policy.check("https://user@modl-exports.s3.us-east-005.backblazeb2.com/a.zip?X-Amz-Signature=abc")).isEmpty();
        assertThat(policy.check("https://modl-exports.s3.us-east-005.backblazeb2.com:8443/a.zip?X-Amz-Signature=abc")).isEmpty();
        assertThat(policy.check("https://modl-exports.s3.us-east-005.backblazeb2.com/a.zip")).isEmpty();
        assertThat(policy.check("https://MODL-exports.s3.us-east-005.backblazeb2.com/a.zip?X-Amz-Signature=abc")).isEmpty();
    }

    @Test
    void theDownloadChecksTheAddressItConnectsToNotOnlyTheOneSeenWhenTheLinkWasPasted() throws Exception {
        AtomicInteger lookups = new AtomicInteger();
        PublicAddressResolver rebinding = new PublicAddressResolver(host -> {
            lookups.incrementAndGet();
            return new InetAddress[] {InetAddress.getByName("10.0.0.5")};
        });

        try (HttpArchiveTransport transport = new HttpArchiveTransport(rebinding)) {
            assertThatThrownBy(() -> transport.get(LINK, 0, null)).isInstanceOf(PublicAddressResolver.NonPublicAddressException.class);
            assertThatThrownBy(() -> transport.get(LINK, 0, null)).isInstanceOf(PublicAddressResolver.NonPublicAddressException.class);
        }
        assertThat(lookups.get()).isEqualTo(2);
    }

    private static void assertReason(Runnable action, ImportReason reason) {
        assertThatThrownBy(action::run).isInstanceOf(ImportFailure.class)
            .extracting(failure -> ((ImportFailure) failure).reason()).isEqualTo(reason);
    }

    private static ByteArrayInputStream stream(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    private static ArchiveTransport.Response refusal(int status, List<AtomicBoolean> closed) {
        AtomicBoolean bodyClosed = new AtomicBoolean();
        closed.add(bodyClosed);
        return new ArchiveTransport.Response(status, OptionalLong.empty(), Optional.empty(), closeRecording("", bodyClosed));
    }

    private static InputStream closeRecording(String content, AtomicBoolean closed) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public void close() {
                closed.set(true);
            }
        };
    }

    private static InputStream failingAfter(byte[] content, int length) {
        return new InputStream() {
            private int position;

            @Override
            public int read() throws IOException {
                if (position >= length) {
                    throw new IOException("Connection reset");
                }
                return content[position++] & 0xFF;
            }

            @Override
            public int read(byte[] buffer, int offset, int count) throws IOException {
                if (position >= length) {
                    throw new IOException("Connection reset");
                }
                int read = Math.min(count, length - position);
                System.arraycopy(content, position, buffer, offset, read);
                position += read;
                return read;
            }
        };
    }
}
