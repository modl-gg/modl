package gg.modl.backend.media.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.MediaStorageFixture;
import gg.modl.backend.media.upload.MediaValidationGate;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.JooqReplayRepository;
import gg.modl.backend.replay.service.ReplayFiles;
import gg.modl.backend.replay.share.ReplayPublicFiles;
import gg.modl.backend.replay.share.ShareableReplays;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.voice.StoredTestClip;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import gg.modl.backend.voice.service.ShareableVoiceClips;
import gg.modl.backend.voice.service.VoicePlayerNames;
import gg.modl.voice.format.VoiceFormatException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.io.TempDir;

class MediaShareServiceContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String ACTOR = "mod@example.com";
    private static final String MEDIA_ID = "media";
    private static final String VOICE_KEY = "modl_instance/voice/media.modlvoice";
    private static final String REPLAY_KEY = "modl_instance/replays/media.modlreplay";

    private final Server server = TestServers.server("server", "owner@example.com");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void twoLinksCreatedAtOnceShareOneFile(DialectTarget target) throws VoiceFormatException {
        for (MediaKind kind : MediaKind.values()) {
            try (Fixture fixture = new Fixture(target, kind)) {
                fixture.storage.objects().beforeNextWrite(fixture::create);

                fixture.create();

                assertThat(fixture.service.list(kind, MEDIA_ID, MediaShareServiceContractTest::notFound)).hasSize(2);
                fixture.assertHolds(Set.of(fixture.sourceKey(), fixture.shareKey()));
            }
        }
    }

    @SqlContractTest
    void aRefusedLinkLeavesNoFile(DialectTarget target) throws VoiceFormatException {
        for (MediaKind kind : MediaKind.values()) {
            try (Fixture fixture = new Fixture(target, kind)) {
                for (int index = 0; index < MediaShareService.MAX_OPEN_SHARES; index++) {
                    fixture.create();
                }
                String shareKey = fixture.shareKey();
                byte[] shared = fixture.storage.objects().content(shareKey);
                fixture.storage.objects().remove(shareKey);

                assertThatThrownBy(fixture::create).isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("machineCode", MediaShareFailures.SHARE_LIMIT);

                assertThat(fixture.shareKey()).isEqualTo(shareKey);
                assertThat(fixture.storage.objects().keys()).containsExactly(fixture.sourceKey());
                fixture.storage.objects().put(shareKey, shared);
                fixture.assertHolds(Set.of(fixture.sourceKey(), shareKey));
            }
        }
    }

    @SqlContractTest
    void mediaDeletedWhileItsLinkIsCreatedLeavesNoFile(DialectTarget target) throws VoiceFormatException {
        for (MediaKind kind : MediaKind.values()) {
            try (Fixture fixture = new Fixture(target, kind)) {
                fixture.storage.objects().beforeNextWrite(fixture::deleteMedia);

                assertThatThrownBy(fixture::create).isInstanceOf(ResourceNotFoundException.class);

                fixture.assertHolds(Set.of(fixture.sourceKey()));
            }
        }
    }

    @SqlContractTest
    void aSharedFileThatIsGoneFromStorageIsReplacedAndForgotten(DialectTarget target) throws VoiceFormatException {
        for (MediaKind kind : MediaKind.values()) {
            try (Fixture fixture = new Fixture(target, kind)) {
                fixture.create();
                String goneKey = fixture.shareKey();
                fixture.storage.objects().remove(goneKey);

                fixture.create();

                assertThat(fixture.shareKey()).isNotEqualTo(goneKey);
                fixture.assertHolds(Set.of(fixture.sourceKey(), fixture.shareKey()));
            }
        }
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Media not found");
    }

    private final class Fixture implements AutoCloseable {
        private final MediaKind kind;
        private final SqlTestDatabase database;
        private final MediaStorageFixture storage;
        private final JooqVoiceClipRepository clips;
        private final JooqReplayRepository replays;
        private final MediaShareService service;

        private Fixture(DialectTarget target, MediaKind kind) throws VoiceFormatException {
            this.kind = kind;
            database = SqlTestDatabase.start(target, dataDirectory.resolve(kind.id()));
            storage = new MediaStorageFixture(database);
            clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            replays = new JooqReplayRepository(database.dsl(), database.jsonColumns(), database.dialect(), database.childRows());
            PublicUrls urls = mock(PublicUrls.class);
            ShareableMedia media = switch (kind) {
                case REPLAY -> new ShareableReplays(replays, storage.objects(),
                    new ReplayPublicFiles(storage.objects(), new MediaValidationGate()), storage.publicFiles(), urls);
                case VOICE -> new ShareableVoiceClips(clips, mock(VoicePlayerNames.class), storage.objects(), storage.publicFiles(), urls);
            };
            AuditActors actors = mock(AuditActors.class);
            when(actors.account(any(), any())).thenReturn(AuditActor.named("Moderator"));
            service = new MediaShareService(List.of(media), new JooqMediaShareRepository(database.dsl()), new MediaShareTokens(), actors,
                mock(PanelActionAuditor.class), mock(MediaShareViews.class), storage.deletion(), database.unitOfWork(), database.clock());
            switch (kind) {
                case REPLAY -> insertReplay();
                case VOICE -> insertClip();
            }
        }

        void create() {
            service.create(server, ACTOR, kind, MEDIA_ID, MediaShareExpiry.SEVEN_DAYS, MediaShareServiceContractTest::notFound);
        }

        String sourceKey() {
            return switch (kind) {
                case REPLAY -> REPLAY_KEY;
                case VOICE -> VOICE_KEY;
            };
        }

        String shareKey() {
            return Optional.ofNullable(switch (kind) {
                case REPLAY -> replays.findById(MEDIA_ID).orElseThrow().getShareStorageKey();
                case VOICE -> clips.findById(MEDIA_ID).orElseThrow().shareStorageKey();
            }).orElseThrow();
        }

        void deleteMedia() {
            database.unitOfWork().write(() -> switch (kind) {
                case REPLAY -> replays.deleteByIds(List.of(MEDIA_ID));
                case VOICE -> clips.deleteByIds(List.of(MEDIA_ID));
            });
        }

        void assertHolds(Set<String> keys) {
            assertThat(storage.objects().keys()).isEqualTo(keys);
            assertThat(storage.recordedKeys()).isEqualTo(keys);
            assertThat(storage.reservedKeys()).isEmpty();
            assertThat(storage.totalBytes()).isEqualTo(keys.stream().mapToLong(key -> storage.objects().content(key).length).sum());
        }

        private void insertReplay() {
            storage.store(server, REPLAY_KEY, ReplayFiles.withChat("hello"));
            ReplayDocument replay = new ReplayDocument();
            replay.setId(MEDIA_ID);
            replay.setStatus(MediaStatus.COMPLETE);
            replay.setTargetName("Target");
            replay.setCreatedAt(NOW);
            replay.setStorageKey(REPLAY_KEY);
            database.unitOfWork().write(() -> replays.insert(replay));
        }

        private void insertClip() throws VoiceFormatException {
            byte[] archive = VoiceTestClips.threeSpeakers();
            storage.store(server, VOICE_KEY, archive);
            StoredTestClip.insert(database, clips, MEDIA_ID, VOICE_KEY, archive);
        }

        @Override
        public void close() {
            database.close();
        }
    }
}
