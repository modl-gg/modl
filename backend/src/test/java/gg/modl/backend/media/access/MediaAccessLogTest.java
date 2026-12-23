package gg.modl.backend.media.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.service.StaffLookupCache;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MediaAccessLogTest {
    private static final String STAFF = "mod@example.com";

    private final Server server = TestServers.server("server", "owner@example.com");
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));
    private MediaAccessRepository repository;
    private MediaAccessLog log;

    @BeforeEach
    void setUp() {
        repository = mock(MediaAccessRepository.class);
        StaffLookupCache staff = mock(StaffLookupCache.class);
        when(staff.findByEmail(any(), any())).thenReturn(Optional.empty());
        AuditActors actors = mock(AuditActors.class);
        when(actors.account(any(), any())).thenReturn(AuditActor.named("Moderator"));
        log = new MediaAccessLog(repository, staff, actors, new ImmediateUnitOfWork(), clock);
    }

    @Test
    void repeatedReadsWithinTenMinutesWriteOneRow() {
        log.record(server, STAFF, MediaKind.VOICE, "clip", MediaAccessKind.PLAY);
        clock.advance(Duration.ofMinutes(9));
        log.record(server, STAFF, MediaKind.VOICE, "clip", MediaAccessKind.PLAY);

        verify(repository, times(1)).insert(any());

        clock.advance(Duration.ofMinutes(1));
        log.record(server, STAFF, MediaKind.VOICE, "clip", MediaAccessKind.PLAY);

        verify(repository, times(2)).insert(any());
    }

    @Test
    void aDownloadAndAnotherClipAreRecordedApart() {
        log.record(server, STAFF, MediaKind.VOICE, "clip", MediaAccessKind.PLAY);
        log.record(server, STAFF, MediaKind.VOICE, "clip", MediaAccessKind.DOWNLOAD);
        log.record(server, STAFF, MediaKind.VOICE, "other", MediaAccessKind.PLAY);

        verify(repository, times(3)).insert(any());
    }

    @Test
    void aFailedWriteLeavesTheNextReadToBeRecorded() {
        doThrow(new IllegalStateException("database unavailable")).doNothing().when(repository).insert(any());

        assertThatThrownBy(() -> log.record(server, STAFF, MediaKind.VOICE, "clip", MediaAccessKind.PLAY))
            .isInstanceOf(IllegalStateException.class);
        log.record(server, STAFF, MediaKind.VOICE, "clip", MediaAccessKind.PLAY);

        verify(repository, times(2)).insert(any());
    }

    @Test
    void theDeduplicationMapNeverHoldsMoreThanItsCap() {
        for (int i = 0; i <= MediaAccessLog.MAX_TRACKED; i++) {
            log.record(server, STAFF, MediaKind.VOICE, "clip-" + i, MediaAccessKind.PLAY);
        }

        assertThat(log.tracked()).isEqualTo(MediaAccessLog.MAX_TRACKED);
    }
}
