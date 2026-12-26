package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaStorageFixture;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.media.share.CreatedMediaShare;
import gg.modl.backend.media.share.JooqMediaShareRepository;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.backend.media.share.MediaShareService;
import gg.modl.backend.media.share.MediaShareTokens;
import gg.modl.backend.media.share.MediaShareViews;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.voice.StoredTestClip;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import gg.modl.proto.modl.v1.VoiceTrack;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.io.TempDir;

class VoiceShareServiceContractTest {
    private static final String ACTOR = "mod@example.com";
    private static final String VIEWER = "198.51.100.7";
    private static final String CLIP = "clip";
    private static final String CLIP_KEY = "modl_instance/voice/clip.modlvoice";

    private final Server server = TestServers.server("server", "owner@example.com");
    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aLinkServesOnlyTheReportedPlayerAndNeverTheStoredClip(DialectTarget target) throws IOException {
        try (Fixture fixture = new Fixture(target)) {
            CreatedMediaShare created = fixture.share(MediaShareExpiry.SEVEN_DAYS);

            byte[] stored = fixture.storage.objects().content(CLIP_KEY);
            byte[] served = bytes(fixture.service.openFile(created.token()).orElseThrow());

            assertThat(served).isNotEqualTo(stored).isEqualTo(fixture.storage.objects().content(fixture.shareKey()));
            assertThat(VoiceArchives.scan(served).manifest().getTracksList()).extracting(VoiceTrack::getSpeakerUuid)
                .containsExactly(VoiceTestClips.TARGET);
            assertThat(fixture.service.open(created.token(), VIEWER)).get().satisfies(shared -> {
                assertThat(shared.fileSize()).isEqualTo(served.length);
                assertThat(shared.targetName()).isEqualTo("Target");
                assertThat(shared.fileUrl()).isEqualTo("/v1/public/voice-clips/shared/" + created.token() + "/file");
            });
            verify(auditor).recordStaffAction(eq(server), eq(ACTOR), anyString());
        }
    }

    @SqlContractTest
    void aLinkWithoutItsSharedFileServesNothing(DialectTarget target) throws IOException {
        try (Fixture fixture = new Fixture(target)) {
            CreatedMediaShare created = fixture.share(MediaShareExpiry.SEVEN_DAYS);

            fixture.storage.objects().remove(fixture.shareKey());
            fixture.assertServesNothing(created.token());

            fixture.database.unitOfWork().write(() -> fixture.clips.clearShareStorageKey(CLIP));
            fixture.assertServesNothing(created.token());
        }
    }

    @SqlContractTest
    void revokedExpiredAndMalformedLinksServeNothing(DialectTarget target) throws IOException {
        try (Fixture fixture = new Fixture(target)) {
            CreatedMediaShare revoked = fixture.share(MediaShareExpiry.SEVEN_DAYS);
            CreatedMediaShare expiring = fixture.share(MediaShareExpiry.ONE_DAY);

            fixture.service.revoke(server, ACTOR, CLIP, revoked.share().id());
            fixture.assertServesNothing(revoked.token());
            fixture.assertServesNothing("short");
            assertThat(fixture.service.openFile(expiring.token())).isPresent();

            fixture.database.clock().advance(Duration.ofDays(1));
            fixture.assertServesNothing(expiring.token());
        }
    }

    @SqlContractTest
    void aLinkWhoseAuditEntryFailsIsNotCreated(DialectTarget target) throws IOException {
        try (Fixture fixture = new Fixture(target)) {
            doThrow(new IllegalStateException("audit down")).when(auditor).recordStaffAction(any(), any(), anyString());

            assertThatThrownBy(() -> fixture.share(MediaShareExpiry.SEVEN_DAYS)).hasMessage("audit down");

            assertThat(fixture.service.list(CLIP)).isEmpty();
            assertThat(fixture.storage.objects().keys()).containsExactly(CLIP_KEY);
        }
    }

    private static byte[] bytes(StoredMediaFile file) throws IOException {
        try (InputStream content = file.open()) {
            return content.readAllBytes();
        }
    }

    private final class Fixture implements AutoCloseable {
        private final SqlTestDatabase database;
        private final MediaStorageFixture storage;
        private final JooqVoiceClipRepository clips;
        private final VoiceShareService service;

        private Fixture(DialectTarget target) throws IOException {
            database = SqlTestDatabase.start(target, dataDirectory);
            storage = new MediaStorageFixture(database);
            clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            VoicePlayerNames names = mock(VoicePlayerNames.class);
            VoiceClipStaffService staffClips = mock(VoiceClipStaffService.class);
            when(staffClips.targetNameOf(any())).thenReturn("Target");
            AuditActors actors = mock(AuditActors.class);
            when(actors.account(any(), any())).thenReturn(AuditActor.named("Moderator"));
            ShareableVoiceClips shareable = new ShareableVoiceClips(clips, names, storage.objects(), storage.publicFiles(),
                mock(PublicUrls.class));
            service = new VoiceShareService(new MediaShareService(List.of(shareable), new JooqMediaShareRepository(database.dsl()),
                new MediaShareTokens(), actors, auditor, mock(MediaShareViews.class), storage.deletion(), database.unitOfWork(),
                database.clock()), staffClips, clips, storage.objects());
            byte[] archive = VoiceTestClips.threeSpeakers();
            storage.store(server, CLIP_KEY, archive);
            StoredTestClip.insert(database, clips, CLIP, CLIP_KEY, archive);
        }

        CreatedMediaShare share(MediaShareExpiry expiry) {
            return service.create(server, ACTOR, CLIP, expiry);
        }

        String shareKey() {
            return Optional.ofNullable(clips.findById(CLIP).orElseThrow().shareStorageKey()).orElseThrow();
        }

        void assertServesNothing(String token) {
            assertThat(service.open(token, VIEWER)).isEmpty();
            assertThat(service.openFile(token)).isEmpty();
        }

        @Override
        public void close() {
            database.close();
        }
    }
}
