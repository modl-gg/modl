package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaStorageFixture;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.transcription.job.JooqTranscriptionJobRepository;
import gg.modl.backend.transcription.job.TranscriptionJob;
import gg.modl.backend.transcription.job.TranscriptionJobs;
import gg.modl.backend.transcription.job.TranscriptionRequester;
import gg.modl.backend.transcription.transcript.JooqVoiceTranscriptRepository;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.TranscriptTrackRemapper;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.voice.StoredTestClip;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipLabel;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceLabelVerdict;
import gg.modl.backend.voice.repository.JooqVoiceClipLabelRepository;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import gg.modl.backend.voice.service.VoiceClipRewriter.Marks;
import gg.modl.backend.voice.service.VoiceClipRewriter.Outcome;
import gg.modl.voice.format.VoiceFormatException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.io.TempDir;

class VoiceClipRewriterContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String CLIP = "clip";
    private static final String STAFF = "mod@example.com";
    private static final String SOURCE_KEY = "modl_instance/voice/clip.modlvoice";

    private final Server server = TestServers.server("server", "owner@example.com");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aClipPreservedWhileItIsReducedKeepsItsFileAndSpeakers(DialectTarget target) throws VoiceFormatException {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database, VoiceTestClips.threeSpeakers());
            VoiceClip loaded = fixture.clip();
            List<VoiceClipSpeaker> speakers = fixture.clips.speakers(CLIP);
            fixture.storage.objects().beforeNextWrite(() -> database.unitOfWork()
                .write(() -> fixture.clips.setPreserved(CLIP, "Owner", "appeal", NOW)));

            assertThat(fixture.rewriter.rewrite(server, loaded, VoiceArchives::targetOnly, Marks.minimized(NOW)))
                .isEqualTo(Outcome.PRESERVED);

            assertThat(fixture.clip().storageKey()).isEqualTo(SOURCE_KEY);
            assertThat(fixture.clip().minimizedAt()).isNull();
            assertThat(fixture.clips.speakers(CLIP)).isEqualTo(speakers);
            assertThat(fixture.storage.objects().keys()).containsExactly(SOURCE_KEY);
            assertThat(fixture.storage.recordedKeys()).containsExactly(SOURCE_KEY);
            assertThat(fixture.storage.reservedKeys()).isEmpty();
            assertThat(fixture.storage.totalBytes()).isEqualTo(VoiceTestClips.threeSpeakers().length);
        }
    }

    @SqlContractTest
    void aPurgedSpeakerTakesNothingOfTheOthersAlongEvenWhenOneOfThemHasTwoTracks(DialectTarget target) throws VoiceFormatException {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Fixture fixture = new Fixture(database, VoiceTestClips.bystanderInMonoAndStereo());
            database.unitOfWork().write(() -> List.of(1, 2, 3).forEach(fixture::describe));

            assertThat(fixture.withoutReporter()).isEqualTo(Outcome.REWRITTEN);
            assertThat(fixture.clips.speakers(CLIP)).extracting(VoiceClipSpeaker::speakerUuid)
                .containsExactly(VoiceTestClips.TARGET, VoiceTestClips.BYSTANDER, VoiceTestClips.BYSTANDER);
            assertThat(fixture.transcripts.findByClip(CLIP)).extracting(VoiceTranscript::trackIndex,
                transcript -> transcript.lines().getFirst().text()).containsExactlyInAnyOrder(tuple(1, words(2)), tuple(2, words(3)));
            assertThat(fixture.jobs.findByClip(CLIP)).extracting(TranscriptionJob::trackIndex, TranscriptionJob::id)
                .containsExactlyInAnyOrder(tuple(1, "job-2"), tuple(2, "job-3"));
            assertThat(fixture.labels.findByClip(CLIP)).extracting(VoiceClipLabel::trackIndex, VoiceClipLabel::notes)
                .containsExactlyInAnyOrder(tuple(1, words(2)), tuple(2, words(3)));
            String rewrittenKey = fixture.clip().storageKey();
            assertThat(rewrittenKey).isNotEqualTo(SOURCE_KEY);
            assertThat(fixture.storage.objects().keys()).containsExactly(rewrittenKey);
            assertThat(fixture.storage.recordedKeys()).containsExactly(rewrittenKey);
            assertThat(fixture.storage.reservedKeys()).isEmpty();
            assertThat(fixture.storage.totalBytes()).isEqualTo(fixture.clip().fileSize());
        }
    }

    @SqlContractTest
    void aSnapshotTakenWhileTheClipIsRewrittenPairsEveryTrackWithItsOwnLabel(DialectTarget target) throws VoiceFormatException {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database, VoiceTestClips.bystanderInMonoAndStereo());
            database.unitOfWork().write(() -> List.of(1, 2, 3).forEach(fixture::describe));
            AtomicBoolean rewritten = new AtomicBoolean();

            VoiceClipSnapshot<List<VoiceClipLabel>> snapshot = new VoiceClipSnapshots(fixture.clips, database.unitOfWork())
                .<List<VoiceClipLabel>>find(CLIP, ids -> {
                    if (rewritten.compareAndSet(false, true)) {
                        CompletableFuture.runAsync(fixture::withoutReporter).join();
                    }
                    return Map.of(CLIP, fixture.labels.findByClip(CLIP));
                }).orElseThrow();

            assertThat(fixture.clips.speakers(CLIP)).hasSize(3);
            assertThat(snapshot.speakers()).hasSize(snapshot.clip().trackCount());
            assertThat(snapshot.attachment()).isNotEmpty().allSatisfy(label ->
                assertThat(label.notes()).isEqualTo(words(label.trackIndex() + 4 - snapshot.clip().trackCount())));
        }
    }

    @SqlContractTest
    void labelsForTheRevisionBeforeARewriteAreRefusedAndTheMovedLabelsStay(DialectTarget target) throws VoiceFormatException {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database, VoiceTestClips.bystanderInMonoAndStereo());
            database.unitOfWork().write(() -> List.of(1, 2, 3).forEach(fixture::describe));
            String loaded = fixture.clip().revision();
            RoleAuthorization roles = mock(RoleAuthorization.class);
            when(roles.panelPerformer(server, STAFF)).thenReturn(new RoleAuthorization.PerformerAuthority(STAFF, "moderator", false, true));
            PermissionService permissions = mock(PermissionService.class);
            when(permissions.hasPermission(server, "moderator", PermissionService.PUNISHMENT_MODIFY)).thenReturn(true);
            AuditActors actors = mock(AuditActors.class);
            when(actors.account(server, STAFF)).thenReturn(AuditActor.named("Mod"));
            VoiceClipLabelService service = new VoiceClipLabelService(fixture.clips, fixture.labels, actors,
                mock(PanelActionAuditor.class), roles, permissions, database.unitOfWork(), database.clock());
            fixture.withoutReporter();

            assertThatThrownBy(() -> service.submit(server, STAFF, CLIP, loaded,
                List.of(new VoiceClipLabelService.LabelInput(1, VoiceLabelVerdict.ABUSIVE, "threats"))))
                .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_CHANGED);

            assertThat(fixture.labels.findByClip(CLIP)).extracting(VoiceClipLabel::trackIndex, VoiceClipLabel::notes)
                .containsExactlyInAnyOrder(tuple(1, words(2)), tuple(2, words(3)));
        }
    }

    private static String words(int trackIndex) {
        return "words of track " + trackIndex;
    }

    private final class Fixture {
        private final MediaStorageFixture storage;
        private final JooqVoiceClipRepository clips;
        private final JooqTranscriptionJobRepository jobs;
        private final JooqVoiceTranscriptRepository transcripts;
        private final JooqVoiceClipLabelRepository labels;
        private final VoiceClipRewriter rewriter;

        private Fixture(SqlTestDatabase database, byte[] archive) throws VoiceFormatException {
            storage = new MediaStorageFixture(database);
            clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            jobs = new JooqTranscriptionJobRepository(database.dsl(), database.insertIfAbsent());
            transcripts = new JooqVoiceTranscriptRepository(database.dsl(), database.upserts(), database.jsonColumns());
            labels = new JooqVoiceClipLabelRepository(database.dsl(), database.upserts());
            rewriter = new VoiceClipRewriter(clips, storage.objects(), storage.limits(), storage.metadata(), storage.deletion(),
                database.unitOfWork(), List.of(new TranscriptTrackRemapper(transcripts, jobs), new VoiceClipLabelRemapper(labels)));
            storage.store(server, SOURCE_KEY, archive);
            StoredTestClip.insert(database, clips, CLIP, SOURCE_KEY, archive);
        }

        VoiceClip clip() {
            return clips.findById(CLIP).orElseThrow();
        }

        Outcome withoutReporter() {
            return rewriter.rewrite(server, clip(), archive -> VoiceArchives.without(archive, VoiceTestClips.REPORTER),
                Marks.forgetting(VoiceTestClips.REPORTER));
        }

        void describe(int trackIndex) {
            transcripts.save(new VoiceTranscript(CLIP, trackIndex, "speaches", "whisper", "en", true, true, false, true,
                List.of(new TranscriptLine(0, 0, 500, words(trackIndex), 0.1, false, false)), NOW));
            jobs.enqueue(TranscriptionJobs.queued("job-" + trackIndex, CLIP, trackIndex, TranscriptionLane.REPORT,
                TranscriptionRequester.STAFF, "staff-1", true, NOW));
            labels.save(new VoiceClipLabel(CLIP, trackIndex, VoiceLabelVerdict.CLEAN, words(trackIndex), "Moderator", NOW));
        }
    }
}
