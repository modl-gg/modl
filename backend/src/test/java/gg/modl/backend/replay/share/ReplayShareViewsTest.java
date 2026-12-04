package gg.modl.backend.replay.share;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.replay.repository.ReplayShareRepository;
import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReplayShareViewsTest {
    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final MutableClock clock = new MutableClock(NOW);
    private ReplayShareRepository shares;
    private ScheduledDatabaseJobs databaseJobs;
    private ReplayShareViews views;

    @BeforeEach
    void setUp() {
        shares = mock(ReplayShareRepository.class);
        databaseJobs = mock(ScheduledDatabaseJobs.class);
        UnitOfWork unitOfWork = mock(UnitOfWork.class);
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(unitOfWork).write(any(Runnable.class));
        views = new ReplayShareViews(shares, unitOfWork, databaseJobs, clock);
    }

    @Test
    void viewsDrainedForASkippedFlushAreRecordedByTheNextOne() {
        views.record("share", "203.0.113.0/24");
        views.record("share", "198.51.100.0/24");
        when(databaseJobs.run(anyString(), any())).thenReturn(false);

        views.flush();

        verify(shares, never()).addViews(anyString(), anyLong(), any());
        runJobsForReal();
        clock.advance(Duration.ofMinutes(1));

        views.flush();
        views.flush();

        verify(shares, times(1)).addViews("share", 2L, NOW);
    }

    @Test
    void restoredViewsMergeWithViewsRecordedMeanwhile() {
        views.record("share", "203.0.113.0/24");
        when(databaseJobs.run(anyString(), any())).thenReturn(false);
        views.flush();
        clock.advance(Duration.ofSeconds(30));
        views.record("share", "198.51.100.0/24");
        runJobsForReal();

        views.flush();

        verify(shares, times(1)).addViews("share", 2L, NOW.plusSeconds(30));
    }

    private void runJobsForReal() {
        when(databaseJobs.run(anyString(), any())).thenAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return true;
        });
    }
}
