package gg.modl.backend.replay.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.media.share.CreatedMediaShare;
import gg.modl.backend.media.share.JooqMediaShareRepository;
import gg.modl.backend.media.share.MediaShare;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.backend.media.share.MediaShareService;
import gg.modl.backend.media.share.MediaShareTokens;
import gg.modl.backend.media.share.MediaShareViews;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.JooqReplayRepository;
import gg.modl.backend.replay.service.ReplayService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;

class ReplayShareServiceContractTest {
    private static final String ACTOR = "mod@example.com";
    private static final String VIEWER = "198.51.100.7";
    private final Server server = TestServers.server("server", "owner@example.com");
    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final ReplayService replayService = mock(ReplayService.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aCreatedLinkOpensUntilItIsRevokedAndStoresOnlyTheTokenHash(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            ReplayShareService service = service(database);
            insertReplay(database, "replay", ReplayDocument.STATUS_COMPLETE);

            CreatedMediaShare created = service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS);

            assertThat(created.url()).isEqualTo("https://panel.example/replay/" + created.token());
            assertThat(created.share().tokenHash()).isEqualTo(MediaShareTokens.hash(created.token())).isNotEqualTo(created.token());
            assertThat(created.share().createdBy()).isEqualTo("Moderator");
            assertThat(created.share().expiresAt()).isEqualTo(SqlTestDatabase.START.plus(Duration.ofDays(7)));
            assertThat(service.open(server, created.token(), VIEWER)).get()
                .satisfies(shared -> {
                    assertThat(shared.serverName()).isEqualTo("Example Network");
                    assertThat(shared.fileUrl()).isEqualTo("/v1/public/replays/shared/" + created.token() + "/file");
                });
            verify(auditor).recordStaffAction(eq(server), eq(ACTOR), eq("Shared the replay of Target, expires 2026-01-08T00:00:00Z"));

            service.revoke(server, ACTOR, "replay", created.share().id());
            service.revoke(server, ACTOR, "replay", created.share().id());

            assertThat(service.open(server, created.token(), VIEWER)).isEmpty();
            verify(auditor, times(1)).recordStaffAction(eq(server), eq(ACTOR), eq("Revoked a share link of the replay of Target"));
            assertThat(service.list("replay")).singleElement().extracting(MediaShare::revokedAt).isNotNull();
        }
    }

    @SqlContractTest
    void aLinkWhoseAuditEntryFailsIsNotCreated(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            ReplayShareService service = service(database);
            insertReplay(database, "replay", ReplayDocument.STATUS_COMPLETE);
            doThrow(new IllegalStateException("audit down")).when(auditor).recordStaffAction(any(), any(), anyString());

            assertThatThrownBy(() -> service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS))
                .isInstanceOf(IllegalStateException.class);

            assertThat(service.list("replay")).isEmpty();
        }
    }

    @SqlContractTest
    void anExpiredLinkAndAMalformedTokenOpenNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            ReplayShareService service = service(database);
            insertReplay(database, "replay", ReplayDocument.STATUS_COMPLETE);
            CreatedMediaShare created = service.create(server, ACTOR, "replay", MediaShareExpiry.ONE_DAY);

            database.clock().advance(Duration.ofDays(1));

            assertThat(service.open(server, created.token(), VIEWER)).isEmpty();
            assertThat(service.open(server, "short", VIEWER)).isEmpty();
            assertThat(service.openFile(created.token())).isEmpty();
        }
    }

    @SqlContractTest
    void aLinkThatNeverExpiresKeepsOpening(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            ReplayShareService service = service(database);
            insertReplay(database, "replay", ReplayDocument.STATUS_COMPLETE);
            CreatedMediaShare created = service.create(server, ACTOR, "replay", MediaShareExpiry.NEVER);

            database.clock().advance(Duration.ofDays(3650));

            assertThat(created.share().expiresAt()).isNull();
            assertThat(service.open(server, created.token(), VIEWER)).isPresent();
            verify(auditor).recordStaffAction(eq(server), eq(ACTOR), eq("Shared the replay of Target, never expires"));
        }
    }

    @SqlContractTest
    void eachViewerCountsOncePerWindowAndTheFileIsAPureRead(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaShareViews views = views(database);
            ReplayShareService service = service(database, views);
            insertReplay(database, "replay", ReplayDocument.STATUS_COMPLETE);
            when(replayService.completedFile("replay")).thenReturn(Optional.of(mock(StoredMediaFile.class)));
            CreatedMediaShare created = service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS);

            service.open(server, created.token(), VIEWER);
            service.open(server, created.token(), VIEWER);
            service.open(server, created.token(), "203.0.113.9");
            assertThat(service.openFile(created.token())).isPresent();
            assertThat(service.list("replay")).singleElement().extracting(MediaShare::viewCount).isEqualTo(0L);

            views.flush();
            assertThat(service.list("replay")).singleElement().satisfies(share -> {
                assertThat(share.viewCount()).isEqualTo(2L);
                assertThat(share.lastViewedAt()).isEqualTo(database.clock().instant());
            });

            database.clock().advance(MediaShareViews.VIEWER_WINDOW);
            service.open(server, created.token(), VIEWER);
            views.flush();
            assertThat(service.list("replay")).singleElement().extracting(MediaShare::viewCount).isEqualTo(3L);
        }
    }

    @SqlContractTest
    void incompleteOrUnknownReplaysCannotBeSharedAndTheLinkCountIsCapped(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            ReplayShareService service = service(database);
            insertReplay(database, "pending", ReplayDocument.STATUS_PENDING);
            insertReplay(database, "replay", ReplayDocument.STATUS_COMPLETE);

            assertThatThrownBy(() -> service.create(server, ACTOR, "pending", MediaShareExpiry.ONE_DAY))
                .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> service.list("missing")).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> service.revoke(server, ACTOR, "replay", "missing"))
                .isInstanceOf(ResourceNotFoundException.class);

            IntStream.range(0, MediaShareService.MAX_OPEN_SHARES)
                .forEach(index -> service.create(server, ACTOR, "replay", MediaShareExpiry.ONE_DAY));
            assertThatThrownBy(() -> service.create(server, ACTOR, "replay", MediaShareExpiry.ONE_DAY))
                .isInstanceOf(ConflictException.class);
            service.revoke(server, ACTOR, "replay", service.list("replay").getFirst().id());
            service.create(server, ACTOR, "replay", MediaShareExpiry.ONE_DAY);
        }
    }

    private ReplayShareService service(SqlTestDatabase database) {
        return service(database, views(database));
    }

    private static MediaShareViews views(SqlTestDatabase database) {
        ScheduledDatabaseJobs jobs = mock(ScheduledDatabaseJobs.class);
        doAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return true;
        }).when(jobs).run(anyString(), any());
        return new MediaShareViews(new JooqMediaShareRepository(database.dsl()), database.unitOfWork(), jobs,
            database.clock());
    }

    private ReplayShareService service(SqlTestDatabase database, MediaShareViews views) {
        GeneralSettingsService general = mock(GeneralSettingsService.class);
        when(general.getGeneralSettings(any())).thenReturn(GeneralSettings.builder().serverDisplayName("Example Network").build());
        AuditActors actors = mock(AuditActors.class);
        when(actors.account(any(), any())).thenReturn(AuditActor.named("Moderator"));
        PublicUrls urls = mock(PublicUrls.class);
        when(urls.sharedReplay(anyString())).thenAnswer(call -> "https://panel.example/replay/" + call.getArgument(0));
        JooqReplayRepository replays = new JooqReplayRepository(database.dsl(), database.jsonColumns(), database.dialect(), database.childRows());
        MediaShareService mediaShares = new MediaShareService(List.of(new ShareableReplays(replays, urls)),
            new JooqMediaShareRepository(database.dsl()), new MediaShareTokens(), actors, auditor, views,
            mock(StorageDeletionService.class), database.unitOfWork(), database.clock());
        return new ReplayShareService(replays, replayService, general, mediaShares);
    }

    private static void insertReplay(SqlTestDatabase database, String id, String status) {
        ReplayDocument replay = new ReplayDocument();
        replay.setId(id);
        replay.setStatus(status);
        replay.setTargetName("Target");
        replay.setCreatedAt(SqlTestDatabase.START);
        replay.setStorageKey("modl_instance/replays/" + id + ".modlreplay");
        JooqReplayRepository replays = new JooqReplayRepository(database.dsl(), database.jsonColumns(), database.dialect(), database.childRows());
        database.unitOfWork().write(() -> replays.insert(replay));
    }
}
