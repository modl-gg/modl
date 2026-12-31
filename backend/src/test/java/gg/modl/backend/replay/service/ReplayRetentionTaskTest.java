package gg.modl.backend.replay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.backup.RestoredDatabaseMarker;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.media.retention.MediaCursor;
import gg.modl.backend.media.retention.MediaRetentionSweep;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.replay.settings.ReplayRetentionSettings;
import gg.modl.backend.replay.settings.ReplayRetentionSettingsService;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.support.TestServers;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReplayRetentionTaskTest {
    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
    private static final Instant CUTOFF = NOW.minus(Duration.ofDays(10));

    private static final MediaCursor FROM_THE_START = new MediaCursor(Instant.EPOCH, "");

    @TempDir
    Path directory;

    private final Server server = TestServers.server("server", "admin@example.com");
    private final AtomicLong nanos = new AtomicLong();
    private final AtomicBoolean running = new AtomicBoolean(true);
    private ReplayRetentionSettingsService settingsService;
    private ReplayRepository replayRepository;
    private MediaDeletionService deletionService;
    private ReplayRetentionTask task;

    @BeforeEach
    void setUp() {
        settingsService = mock(ReplayRetentionSettingsService.class);
        when(settingsService.getReplayRetentionSettings(server)).thenReturn(new ReplayRetentionSettings(true, 10));
        replayRepository = mock(ReplayRepository.class);
        deletionService = mock(MediaDeletionService.class);
        TimedDrain drain = new TimedDrain(500, 1_000, Duration.ofMinutes(2), nanos::get, running::get);
        task = new ReplayRetentionTask(settingsService, replayRepository, new MediaRetentionSweep(deletionService, drain),
            new RestoredDatabaseMarker(directory));
    }

    @Test
    void anUploadIsCalledUnusableOnlyLongAfterItsReservationCouldBeConfirmed() {
        assertThat(MediaRetentionSweep.UNUSABLE_AGE)
            .isGreaterThan(UploadTarget.VALIDITY.plus(StorageLimitPolicy.CONFIRMATION_GRACE).multipliedBy(10));
    }

    @Test
    void replaysThatNeverBecameUsableAreDeletedAfterADayWhateverHoldsThemAlsoWithRetentionOff() {
        when(settingsService.getReplayRetentionSettings(server)).thenReturn(new ReplayRetentionSettings(false, 10));
        when(replayRepository.findUnusable(eq(NOW.minus(MediaRetentionSweep.UNUSABLE_AGE)), eq(FROM_THE_START), anyInt()))
            .thenReturn(List.of(replay("pending"), replay("failed")));
        when(deletionService.delete(server, MediaKind.REPLAY, List.of("pending", "failed"))).thenReturn(2L);

        assertThat(task.purge(server, NOW)).isEqualTo(2);

        verify(replayRepository, never()).findCompletedBefore(any(), any(), anyInt());
        verify(deletionService, never()).deleteUnheld(any(), any(), any());
    }

    @Test
    void anExpiredReplayIsHandedToTheDeletionWhichDecidesTheHolds() {
        when(replayRepository.findCompletedBefore(eq(CUTOFF), eq(FROM_THE_START), anyInt()))
            .thenReturn(List.of(replay("free"), replay("attached"), replay("evidence")));
        when(deletionService.deleteUnheld(server, MediaKind.REPLAY, List.of("free", "attached", "evidence"))).thenReturn(1L);

        assertThat(task.purge(server, NOW)).isEqualTo(1);

        verify(deletionService, never()).delete(server, MediaKind.REPLAY, List.of("free", "attached", "evidence"));
    }

    @Test
    void moreHeldReplaysThanTwentyThousandDoNotStarveTheOnesBehindThem() {
        expired(IntStream.range(0, 24_000).mapToObj(index -> replay("%05d".formatted(index))).toList());
        when(deletionService.deleteUnheld(eq(server), eq(MediaKind.REPLAY), any()))
            .thenAnswer(invocation -> invocation.<List<String>>getArgument(2).contains("23999") ? 1L : 0L);

        assertThat(task.purge(server, NOW)).isEqualTo(1);
    }

    @Test
    void thePageThatRunsWhenBulkWorkPausesIsTheLastOne() {
        expired(IntStream.range(0, 1_000).mapToObj(index -> replay("%05d".formatted(index))).toList());
        when(deletionService.deleteUnheld(eq(server), eq(MediaKind.REPLAY), any())).thenAnswer(invocation -> {
            running.set(false);
            return (long) invocation.<List<String>>getArgument(2).size();
        });

        assertThat(task.purge(server, NOW)).isEqualTo(MediaRetentionSweep.PAGE_SIZE);
    }

    @Test
    void theSweepEndsWhenItsTimeIsUsedUp() {
        expired(IntStream.range(0, 1_000).mapToObj(index -> replay("%05d".formatted(index))).toList());
        when(deletionService.deleteUnheld(eq(server), eq(MediaKind.REPLAY), any())).thenAnswer(invocation -> {
            nanos.addAndGet(Duration.ofSeconds(70).toNanos());
            return (long) invocation.<List<String>>getArgument(2).size();
        });

        assertThat(task.purge(server, NOW)).isEqualTo(2L * MediaRetentionSweep.PAGE_SIZE);
    }

    @Test
    void aSweepThatRanOutOfTimeOnHeldReplaysIsContinuedByTheNextOneAndThenStartsOver() {
        expired(IntStream.range(0, 1_000).mapToObj(index -> replay("%05d".formatted(index))).toList());
        List<String> firstOfPage = new ArrayList<>();
        when(deletionService.deleteUnheld(eq(server), eq(MediaKind.REPLAY), any())).thenAnswer(invocation -> {
            List<String> page = invocation.getArgument(2);
            nanos.addAndGet(Duration.ofSeconds(70).toNanos());
            page.stream().findFirst().ifPresent(firstOfPage::add);
            return page.contains("00999") ? 1L : 0L;
        });

        List<Long> removed = IntStream.range(0, 4).mapToObj(run -> task.purge(server, NOW)).toList();

        assertThat(removed).containsExactly(0L, 0L, 1L, 0L);
        assertThat(firstOfPage).containsExactly("00000", "00200", "00400", "00600", "00800", "00000", "00200");
    }

    private void expired(List<ReplayDocument> replays) {
        when(replayRepository.findCompletedBefore(eq(CUTOFF), any(), anyInt())).thenAnswer(invocation -> {
            MediaCursor cursor = invocation.getArgument(1);
            int limit = invocation.getArgument(2);
            int from = cursor.id().isEmpty() ? 0 : Integer.parseInt(cursor.id()) + 1;
            return replays.subList(from, Math.min(from + limit, replays.size()));
        });
    }

    private static ReplayDocument replay(String id) {
        ReplayDocument replay = new ReplayDocument();
        replay.setId(id);
        replay.setCreatedAt(NOW.minus(Duration.ofDays(20)));
        return replay;
    }
}
