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
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.MediaStorageFixture;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.media.share.CreatedMediaShare;
import gg.modl.backend.media.share.JooqMediaShareRepository;
import gg.modl.backend.media.share.MediaPublicFileSweeper;
import gg.modl.backend.media.share.MediaShare;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.backend.media.share.MediaShareService;
import gg.modl.backend.media.share.MediaShareTokens;
import gg.modl.backend.media.share.MediaShareViews;
import gg.modl.backend.media.upload.MediaValidationGate;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.JooqReplayRepository;
import gg.modl.backend.replay.service.ReplayFiles;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;

class ReplayShareServiceContractTest {
    private static final String ACTOR = "mod@example.com";
    private static final String VIEWER = "198.51.100.7";
    private static final String SECRET = "meet me at the hidden base";
    private static final String REPLAY_KEY = keyOf("replay");

    private final Server server = TestServers.server("server", "owner@example.com");
    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aCreatedLinkOpensUntilItIsRevokedAndStoresOnlyTheTokenHash(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);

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
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);
            doThrow(new IllegalStateException("audit down")).when(auditor).recordStaffAction(any(), any(), anyString());

            assertThatThrownBy(() -> service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS))
                .isInstanceOf(IllegalStateException.class);

            assertThat(service.list("replay")).isEmpty();
        }
    }

    @SqlContractTest
    void anExpiredLinkAndAMalformedTokenOpenNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);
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
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);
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
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage, views);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);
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
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "pending", MediaStatus.PENDING);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);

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

    @SqlContractTest
    void aLinkServesACopyWithoutChatAndNeverTheStoredFile(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);
            byte[] stored = storage.objects().content(REPLAY_KEY);
            assertThat(ReplayFiles.text(stored)).contains(SECRET);

            CreatedMediaShare created = service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS);

            byte[] served = bytes(service.openFile(created.token()).orElseThrow());
            assertThat(served).isNotEqualTo(stored);
            assertThat(ReplayFiles.text(served)).doesNotContain(SECRET);
            assertThat(service.open(server, created.token(), VIEWER)).get()
                .satisfies(shared -> assertThat(shared.fileSize()).isEqualTo(served.length));
            assertThat(storage.objects().content(REPLAY_KEY)).isEqualTo(stored);
            assertThat(storage.recordedKeys()).containsExactlyInAnyOrder(REPLAY_KEY, shareKey(database, "replay"));
            assertThat(storage.reservedKeys()).isEmpty();
            assertThat(storage.totalBytes()).isEqualTo(stored.length + served.length);
        }
    }

    @SqlContractTest
    void aSecondLinkReusesTheSharedFileAndTheLastRevokeRemovesIt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);

            CreatedMediaShare first = service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS);
            String shareKey = shareKey(database, "replay");
            CreatedMediaShare second = service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS);

            assertThat(shareKey(database, "replay")).isEqualTo(shareKey);
            assertThat(storage.objects().keys()).containsExactlyInAnyOrder(REPLAY_KEY, shareKey);

            service.revoke(server, ACTOR, "replay", first.share().id());
            assertThat(service.openFile(second.token())).isPresent();

            service.revoke(server, ACTOR, "replay", second.share().id());
            assertThat(replays(database).findById("replay").orElseThrow().getShareStorageKey()).isNull();
            assertOnlyTheStoredFileIsLeft(storage);
        }
    }

    @SqlContractTest
    void theSweepRemovesTheSharedFileOfALinkThatExpired(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaStorageFixture storage = new MediaStorageFixture(database);
            MediaShareService mediaShares = mediaShares(database, storage, views(database));
            ReplayShareService service = service(database, storage, mediaShares);
            MediaPublicFileSweeper sweeper = new MediaPublicFileSweeper(mediaShares,
                new TimedDrain(500, 10, Duration.ofMinutes(2), () -> 0L, () -> true));
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);
            service.create(server, ACTOR, "replay", MediaShareExpiry.ONE_DAY);
            assertThat(sweeper.purge(server, database.clock().instant())).isZero();

            database.clock().advance(Duration.ofDays(1));

            assertThat(sweeper.purge(server, database.clock().instant())).isEqualTo(1L);
            assertThat(replays(database).findById("replay").orElseThrow().getShareStorageKey()).isNull();
            assertOnlyTheStoredFileIsLeft(storage);
        }
    }

    @SqlContractTest
    void aLinkWithoutASharedFileGetsOneWhenItsPageOpensAndServesNothingBefore(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);
            CreatedMediaShare created = service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS);
            forgetSharedFile(database, storage);

            assertThat(service.openFile(created.token())).isEmpty();
            assertThat(storage.objects().keys()).containsExactly(REPLAY_KEY);

            assertThat(service.open(server, created.token(), VIEWER)).isPresent();
            String shareKey = shareKey(database, "replay");
            assertThat(service.open(server, created.token(), VIEWER)).isPresent();

            assertThat(shareKey(database, "replay")).isEqualTo(shareKey);
            assertThat(ReplayFiles.text(bytes(service.openFile(created.token()).orElseThrow()))).doesNotContain(SECRET);
            assertThat(storage.recordedKeys()).containsExactlyInAnyOrder(REPLAY_KEY, shareKey);
        }
    }

    @SqlContractTest
    void aDamagedReplayCannotBeSharedAndAnOlderLinkToItOpensNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);
            CreatedMediaShare older = service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS);
            forgetSharedFile(database, storage);
            storage.objects().put(REPLAY_KEY, "not a replay".getBytes(StandardCharsets.UTF_8));

            assertThatThrownBy(() -> service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasFieldOrPropertyWithValue("machineCode", ReplayShareService.REPLAY_NOT_FOUND);
            assertThat(service.open(server, older.token(), VIEWER)).isEmpty();
            assertThat(service.openFile(older.token())).isEmpty();

            assertThat(service.list("replay")).extracting(MediaShare::id).containsExactly(older.share().id());
            assertThat(storage.objects().keys()).containsExactly(REPLAY_KEY);
            assertThat(storage.reservedKeys()).isEmpty();
        }
    }

    @SqlContractTest
    void aReplayWhoseFileIsGoneCannotBeShared(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE);
            storage.objects().remove(REPLAY_KEY);

            assertThatThrownBy(() -> service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasFieldOrPropertyWithValue("machineCode", ReplayShareService.REPLAY_NOT_FOUND);
            assertThat(service.list("replay")).isEmpty();
        }
    }

    @SqlContractTest
    void aReplayFromBeforeVersionFiveIsSharedWithoutItsChat(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            MediaStorageFixture storage = new MediaStorageFixture(database);
            ReplayShareService service = service(database, storage);
            insertReplay(database, storage, "replay", MediaStatus.COMPLETE, ReplayFiles.legacyWithChat(4, SECRET));

            CreatedMediaShare created = service.create(server, ACTOR, "replay", MediaShareExpiry.SEVEN_DAYS);

            byte[] served = bytes(service.openFile(created.token()).orElseThrow());
            assertThat(ReplayFiles.text(served)).startsWith("MODL").doesNotContain(SECRET);
        }
    }

    private static void assertOnlyTheStoredFileIsLeft(MediaStorageFixture storage) {
        assertThat(storage.objects().keys()).containsExactly(REPLAY_KEY);
        assertThat(storage.recordedKeys()).isEqualTo(Set.of(REPLAY_KEY));
        assertThat(storage.reservedKeys()).isEmpty();
        assertThat(storage.totalBytes()).isEqualTo(storage.objects().content(REPLAY_KEY).length);
    }

    private void forgetSharedFile(SqlTestDatabase database, MediaStorageFixture storage) {
        database.unitOfWork().write(() -> {
            String shareKey = replays(database).clearShareStorageKey("replay").orElseThrow();
            storage.deletion().deleteWithUnit(server, List.of(shareKey));
        });
    }

    private static String shareKey(SqlTestDatabase database, String replayId) {
        return Optional.ofNullable(replays(database).findById(replayId).orElseThrow().getShareStorageKey()).orElseThrow();
    }

    private static byte[] bytes(StoredMediaFile file) {
        try (InputStream content = file.open()) {
            return content.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ReplayShareService service(SqlTestDatabase database, MediaStorageFixture storage) {
        return service(database, storage, views(database));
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

    private ReplayShareService service(SqlTestDatabase database, MediaStorageFixture storage, MediaShareViews views) {
        return service(database, storage, mediaShares(database, storage, views));
    }

    private static ReplayShareService service(SqlTestDatabase database, MediaStorageFixture storage, MediaShareService mediaShares) {
        GeneralSettingsService general = mock(GeneralSettingsService.class);
        when(general.getGeneralSettings(any())).thenReturn(GeneralSettings.builder().serverDisplayName("Example Network").build());
        return new ReplayShareService(replays(database), storage.objects(), general, mediaShares);
    }

    private MediaShareService mediaShares(SqlTestDatabase database, MediaStorageFixture storage, MediaShareViews views) {
        AuditActors actors = mock(AuditActors.class);
        when(actors.account(any(), any())).thenReturn(AuditActor.named("Moderator"));
        PublicUrls urls = mock(PublicUrls.class);
        when(urls.sharedReplay(anyString())).thenAnswer(call -> "https://panel.example/replay/" + call.getArgument(0));
        ShareableReplays shareable = new ShareableReplays(replays(database), storage.objects(),
            new ReplayPublicFiles(storage.objects(), new MediaValidationGate()), storage.publicFiles(), urls);
        return new MediaShareService(List.of(shareable), new JooqMediaShareRepository(database.dsl()), new MediaShareTokens(), actors,
            auditor, views, storage.deletion(), database.unitOfWork(), database.clock());
    }

    private static JooqReplayRepository replays(SqlTestDatabase database) {
        return new JooqReplayRepository(database.dsl(), database.jsonColumns(), database.dialect(), database.childRows());
    }

    private static String keyOf(String replayId) {
        return "modl_instance/replays/" + replayId + ".modlreplay";
    }

    private void insertReplay(SqlTestDatabase database, MediaStorageFixture storage, String id, MediaStatus status) {
        insertReplay(database, storage, id, status, ReplayFiles.withChat(SECRET));
    }

    private void insertReplay(SqlTestDatabase database, MediaStorageFixture storage, String id, MediaStatus status, byte[] file) {
        ReplayDocument replay = new ReplayDocument();
        replay.setId(id);
        replay.setStatus(status);
        replay.setTargetName("Target");
        replay.setCreatedAt(SqlTestDatabase.START);
        replay.setStorageKey(keyOf(id));
        storage.store(server, keyOf(id), file);
        database.unitOfWork().write(() -> replays(database).insert(replay));
    }
}
