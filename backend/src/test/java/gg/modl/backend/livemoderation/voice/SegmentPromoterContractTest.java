package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.livemoderation.voice.LiveVoiceFixtures.SPEAKER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.media.upload.MediaValidationGate;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.UnattachedUploadProperties;
import gg.modl.backend.storage.UploadLimits;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.local.UploadSigner;
import gg.modl.backend.storage.repository.JooqStorageFileRepository;
import gg.modl.backend.storage.repository.JooqStorageReservationRepository;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.storage.service.UploadAttachments;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.transcription.job.SpeechTranscript;
import gg.modl.backend.transcription.transcript.JooqVoiceTranscriptRepository;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import gg.modl.backend.voice.service.VoiceClipConfirmationService;
import gg.modl.backend.voice.service.VoiceClipFileValidator;
import gg.modl.backend.voice.service.VoiceExemptionService;
import gg.modl.backend.voice.service.VoicePlayerNames;
import gg.modl.backend.voice.service.VoiceStoragePressure;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

class SegmentPromoterContractTest {
    private static final Server SERVER = TestServers.server("server", "admin@example.com");
    private static final Speaker STEVE = new Speaker("player-1", SPEAKER, "Steve");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aFlaggedSegmentIsKeptAsAConfirmedClipWithItsTranscript(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory, 0)) {
            SpeechTranscript transcript = LiveVoiceFixtures.transcript("you banana");

            String clipId = fixture.promoter.promote(LiveVoiceFixtures.segment(), STEVE, transcript).orElseThrow();

            VoiceClip clip = fixture.clips.findById(clipId).orElseThrow();
            assertThat(clip.status()).isEqualTo(MediaStatus.COMPLETE);
            assertThat(clip.reason()).isEqualTo(VoiceClipReason.LIVE_FLAG);
            assertThat(clip.requesterKind()).isEqualTo(CaptureRequesterKind.BACKEND);
            assertThat(clip.uploaderKeyId()).isEqualTo("key-lobby");
            assertThat(clip.uploaderScope()).isEqualTo(ServerKeyScope.BEHIND_PROXY);
            assertThat(clip.trackCount()).isEqualTo(1);
            assertThat(fixture.objects()).containsExactly(clip.storageKey());
            VoiceTranscript stored = fixture.transcripts.findByClip(clipId).getFirst();
            assertThat(stored.fullTrack()).isTrue();
            assertThat(stored.lines()).isEqualTo(transcript.lines());
        }
    }

    @SqlContractTest
    void aSegmentIsNotKeptWhenTheStorageIsFull(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory, 1)) {
            assertThat(fixture.promoter.promote(LiveVoiceFixtures.segment(), STEVE, LiveVoiceFixtures.transcript("you banana"))).isEmpty();

            assertThat(fixture.objects()).isEmpty();
        }
    }

    @SqlContractTest
    void aSegmentWhoseFileCannotBeWrittenIsNotKept(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory, 0)) {
            doThrow(new IllegalStateException("unwritable")).when(fixture.storage).write(anyString(), any(), anyLong(), anyString());

            assertThat(fixture.promoter.promote(LiveVoiceFixtures.segment(), STEVE, LiveVoiceFixtures.transcript("you banana"))).isEmpty();

            assertThat(fixture.objects()).isEmpty();
        }
    }

    @SqlContractTest
    void aClipWhoseTranscriptCannotBeSavedIsRemoved(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory, 0)) {
            doThrow(new IllegalStateException("unavailable")).when(fixture.transcripts).save(any());

            assertThat(fixture.promoter.promote(LiveVoiceFixtures.segment(), STEVE, LiveVoiceFixtures.transcript("you banana"))).isEmpty();

            String clipId = fixture.clips.findOldestComplete(null, 1).getFirst().id();
            verify(fixture.deletion).delete(SERVER, MediaKind.VOICE, List.of(clipId));
        }
    }

    @SqlContractTest
    void discardingClipsRemovesOnlyThoseNothingHolds(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory, 0)) {
            fixture.promoter.discard(List.of("clip-1"));

            verify(fixture.deletion).deleteUnheld(SERVER, MediaKind.VOICE, List.of("clip-1"));
        }
    }

    @SqlContractTest
    void aFailedDiscardIsNotPassedOn(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory, 0)) {
            doThrow(new IllegalStateException("unavailable")).when(fixture.deletion).deleteUnheld(any(), any(), any());

            assertThatCode(() -> fixture.promoter.discard(List.of("clip-1"))).doesNotThrowAnyException();
        }
    }

    private record Fixture(SqlTestDatabase database, ObjectStorage storage, JooqVoiceClipRepository clips,
                           JooqVoiceTranscriptRepository transcripts, MediaDeletionService deletion, SegmentPromoter promoter) implements AutoCloseable {
        static Fixture start(DialectTarget target, Path dataDirectory, long maxStorageBytes) {
            SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory.resolve("database"));
            ObjectStorage storage = spy(new LocalObjectStorage(dataDirectory.resolve("storage"), new UploadSigner(() -> "signing-key"),
                database.clock()));
            doReturn(true).when(storage).hasCapacityFor(anyLong());
            JooqVoiceClipRepository clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            JooqStorageFileRepository files = new JooqStorageFileRepository(database.dsl(), database.dialect(), database.unitOfWork(),
                database.insertIfAbsent());
            JooqStorageReservationRepository reservations = new JooqStorageReservationRepository(database.dsl(), database.unitOfWork());
            ConfirmedStorageTotal total = new ConfirmedStorageTotal(files);
            UploadLimits uploadLimits = mock(UploadLimits.class);
            when(uploadLimits.maxStorageBytes()).thenReturn(maxStorageBytes);
            when(uploadLimits.limitsTotalStorage()).thenReturn(maxStorageBytes > 0);
            StorageLimitPolicy limits = new StorageLimitPolicy(uploadLimits, total, files, reservations, storage, database.unitOfWork(),
                database.clock(), new BucketPool(), DataSize.ofMegabytes(512), Duration.ofHours(6));
            StorageMetadataService metadata = new StorageMetadataService(files, reservations, total, database.unitOfWork(),
                database.clock(), new UploadAttachments(files, new UnattachedUploadProperties(Duration.ofHours(24)), database.clock()));
            StorageDeletionService deletions = new StorageDeletionService(files, reservations, storage, total, database.unitOfWork(),
                database.clock(), List.of());
            VoicePlayerNames names = mock(VoicePlayerNames.class);
            when(names.namesOf(anyCollection())).thenReturn(Map.of(SPEAKER, "Steve"));
            VoiceExemptionService exemptions = mock(VoiceExemptionService.class);
            VoiceChatSettingsStore voiceChat = mock(VoiceChatSettingsStore.class);
            when(voiceChat.versioned()).thenReturn(new VersionedSettings<>(VoiceChatSettings.DEFAULTS, 1L, SqlTestDatabase.START));
            VoiceClipConfirmationService confirmations = new VoiceClipConfirmationService(clips, storage, limits, metadata, deletions,
                new VoiceClipFileValidator(names, exemptions, voiceChat), new MediaValidationGate(), database.unitOfWork(), database.clock(),
                event -> { });
            MediaDeletionService deletion = mock(MediaDeletionService.class);
            VoiceStoragePressure pressure = new VoiceStoragePressure(limits, uploadLimits, total, clips, deletion,
                mock(OperatorNotice.class), database.clock());
            InstanceContext instance = mock(InstanceContext.class);
            when(instance.instance()).thenReturn(SERVER);
            JooqVoiceTranscriptRepository transcripts = spy(new JooqVoiceTranscriptRepository(database.dsl(), database.upserts(),
                database.jsonColumns()));
            return new Fixture(database, storage, clips, transcripts, deletion, new SegmentPromoter(clips, transcripts, pressure, limits, storage,
                confirmations, deletion, instance, database.unitOfWork(), database.clock()));
        }

        List<@Nullable String> objects() {
            try (Stream<ListedObject> listed = storage.list(StorageNamespace.KEY_PREFIX)) {
                return listed.map(ListedObject::key).toList();
            }
        }

        @Override
        public void close() {
            database.close();
        }
    }
}
