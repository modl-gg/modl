package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.transcription.TranscriptionFailures;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.settings.TranscriptionSettings;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.settings.TranscriptionUsageLimits;
import gg.modl.backend.transcription.transcript.JooqVoiceTranscriptRepository;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;

class TranscriptionJobsContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String TARGET = "00000000-0000-4000-8000-000000000001";
    private static final String REPORTER = "00000000-0000-4000-8000-000000000002";
    private static final String STAFF = "staff-1";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aReportQueuesOnlyTheTargetTrackOfEachCompleteClipOnce(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database);
            fixture.complete("clip-a");
            fixture.complete("clip-b");
            fixture.pending("clip-c");

            assertThat(fixture.service.requestAutomatic(List.of("clip-a", "clip-b", "clip-c"), TranscriptionRequester.REPORT, REPORTER))
                .isEqualTo(2);
            assertThat(fixture.service.requestAutomatic(List.of("clip-a", "clip-b"), TranscriptionRequester.ON_OPEN, REPORTER)).isZero();

            assertThat(fixture.jobs.findByClip("clip-a")).singleElement().satisfies(job -> {
                assertThat(job.trackIndex()).isZero();
                assertThat(job.fullTrack()).isFalse();
                assertThat(job.requestedBy()).isEqualTo(TranscriptionRequester.REPORT);
            });
            assertThat(fixture.jobs.findByClip("clip-c")).isEmpty();
            assertThat(fixture.service.queued()).isEqualTo(2);
        }
    }

    @SqlContractTest
    void oneReporterCannotQueueMoreThanTheHourlyAllowance(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database);
            int allowance = TranscriptionUsageLimits.DEFAULTS.autoPerReporterPerHour();
            List<String> clipIds = IntStream.rangeClosed(0, allowance).mapToObj(index -> "clip-" + index).toList();
            clipIds.forEach(fixture::complete);

            assertThat(fixture.service.requestAutomatic(clipIds, TranscriptionRequester.REPORT, REPORTER)).isEqualTo(allowance);
            assertThat(fixture.service.requestAutomatic(clipIds, TranscriptionRequester.REPORT, REPORTER)).isZero();
            assertThat(fixture.service.requestAutomatic(clipIds, TranscriptionRequester.REPORT, null)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void nothingIsQueuedWithoutAReadyProvider(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database);
            fixture.complete("clip");
            when(fixture.settings.usable()).thenReturn(Optional.empty());

            assertThat(fixture.service.requestAutomatic(List.of("clip"), TranscriptionRequester.REPORT, REPORTER)).isZero();
            BaseApplicationException refusal = assertThrows(BaseApplicationException.class,
                () -> fixture.service.requestManual("clip", STAFF, false));
            assertThat(refusal.getMachineCode()).isEqualTo(TranscriptionFailures.TRANSCRIPTION_NOT_CONFIGURED);
        }
    }

    @SqlContractTest
    void staffTranscribeEveryTrackOrRetryAFailedOneAndAreLimitedPerHour(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database);
            fixture.complete("clip");
            database.unitOfWork().write(() -> fixture.transcripts.save(new VoiceTranscript("clip", 0, "speaches", "whisper", "en", true,
                true, false, true, List.of(new TranscriptLine(0, 0, 500, "words", 0.1, false, false)), NOW)));

            fixture.service.requestManual("clip", STAFF, true);

            assertThat(fixture.jobs.findByClip("clip")).singleElement().satisfies(job -> {
                assertThat(job.trackIndex()).isEqualTo(1);
                assertThat(job.fullTrack()).isTrue();
                assertThat(job.requestedBy()).isEqualTo(TranscriptionRequester.STAFF);
            });

            int limit = TranscriptionUsageLimits.DEFAULTS.manualPerStaffPerHour();
            IntStream.range(1, limit).mapToObj(index -> "other-" + index).forEach(clipId -> {
                fixture.complete(clipId);
                fixture.service.requestManual(clipId, STAFF, false);
            });
            fixture.complete("over");
            BaseApplicationException refusal = assertThrows(BaseApplicationException.class,
                () -> fixture.service.requestManual("over", STAFF, false));
            assertThat(refusal.getMachineCode()).isEqualTo(TranscriptionFailures.TRANSCRIPTION_STAFF_LIMIT);
        }
    }

    @SqlContractTest
    void automaticAndManualRequestsQueueOnceWhenTheirUnitsRunAgain(DialectTarget target) {
        RetryInjection retries = new RetryInjection();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, retries)) {
            Fixture fixture = new Fixture(database);
            fixture.complete("clip-a");
            fixture.complete("clip-b");
            int before = retries.injected();

            assertThat(fixture.service.requestAutomatic(List.of("clip-a"), TranscriptionRequester.REPORT, REPORTER)).isEqualTo(1);
            fixture.service.requestManual("clip-b", STAFF, true);

            assertThat(retries.injected()).isEqualTo(before + 2);
            assertThat(fixture.jobs.findByClip("clip-a")).singleElement().extracting(TranscriptionJob::trackIndex).isEqualTo(0);
            assertThat(fixture.jobs.findByClip("clip-b")).extracting(TranscriptionJob::trackIndex).containsExactlyInAnyOrder(0, 1);
        }
    }

    @SqlContractTest
    void allTracksRequeuesAContextTrackThatWasOnlyTranscribedNearTheTarget(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database);
            fixture.complete("clip");
            database.unitOfWork().write(() -> {
                fixture.jobs.enqueue(TranscriptionJobs.queued("context", "clip", 1, TranscriptionLane.REPORT, TranscriptionRequester.REPORT,
                    REPORTER, false, NOW));
                fixture.transcripts.save(transcript(0, true));
                fixture.transcripts.save(transcript(1, false));
            });
            database.unitOfWork().write(() -> fixture.jobs.claim(fixture.jobs.findById("context").orElseThrow(), NOW.plusSeconds(300), NOW));
            database.unitOfWork().write(() -> fixture.jobs.finish("context", 1, new TranscriptionJobRepository.Settlement(
                TranscriptionJobStatus.DONE, "speaches", "whisper", null, 400), NOW));

            fixture.service.requestManual("clip", STAFF, false);
            assertThat(fixture.jobs.findById("context").orElseThrow().status()).isEqualTo(TranscriptionJobStatus.DONE);

            fixture.service.requestManual("clip", STAFF, true);
            assertThat(fixture.jobs.findById("context").orElseThrow()).satisfies(job -> {
                assertThat(job.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
                assertThat(job.fullTrack()).isTrue();
            });
            assertThat(fixture.jobs.findByClip("clip")).hasSize(1);
        }
    }

    @SqlContractTest
    void allTracksWidensAContextTrackThatIsStillQueuedNearTheTarget(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database);
            fixture.complete("clip");
            database.unitOfWork().write(() -> {
                fixture.jobs.enqueue(TranscriptionJobs.queued("context", "clip", 1, TranscriptionLane.REPORT, TranscriptionRequester.REPORT,
                    REPORTER, false, NOW));
                fixture.transcripts.save(transcript(0, true));
            });
            TranscriptionJob stale = fixture.jobs.findById("context").orElseThrow();

            fixture.service.requestManual("clip", STAFF, true);

            assertThat(fixture.jobs.findById("context").orElseThrow()).satisfies(job -> {
                assertThat(job.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
                assertThat(job.fullTrack()).isTrue();
            });
            assertThat(database.unitOfWork().write(() -> fixture.jobs.claim(stale, NOW.plusSeconds(300), NOW))).isFalse();
            TranscriptionJob widened = fixture.jobs.findById("context").orElseThrow();
            assertThat(database.unitOfWork().write(() -> fixture.jobs.claim(widened, NOW.plusSeconds(300), NOW))).isTrue();
            assertThat(database.unitOfWork().write(() -> fixture.jobs.adopt("context", STAFF, true, NOW))).isFalse();
        }
    }

    @SqlContractTest
    void aStaffRequestTakesOverAnAutomaticJobThatIsStillQueued(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database);
            fixture.complete("clip");
            fixture.service.requestAutomatic(List.of("clip"), TranscriptionRequester.REPORT, REPORTER);
            TranscriptionJob automatic = fixture.jobs.findByClip("clip").getFirst();

            fixture.service.requestManual("clip", STAFF, false);

            assertThat(fixture.jobs.findByClip("clip")).singleElement().satisfies(job -> {
                assertThat(job.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
                assertThat(job.requestedBy()).isEqualTo(TranscriptionRequester.STAFF);
                assertThat(job.requestedById()).isEqualTo(STAFF);
                assertThat(job.fullTrack()).isFalse();
            });
            assertThat(database.unitOfWork().write(() -> fixture.jobs.claim(automatic, NOW.plusSeconds(300), NOW))).isFalse();
        }
    }

    @SqlContractTest
    void aClipSkippedWhileTranscriptionWasOffIsQueuedAgainByTheNextAutomaticRequest(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database);
            fixture.complete("off");
            fixture.complete("silent");
            fixture.service.requestAutomatic(List.of("off", "silent"), TranscriptionRequester.REPORT, REPORTER);
            fixture.skip("off", TranscriptionJob.TRANSCRIPTION_OFF);
            fixture.skip("silent", TranscriptionJobRunner.NO_SPEECH);

            assertThat(fixture.service.awaitingTranscription(List.of("off", "silent"))).containsExactly("off");
            assertThat(fixture.service.requestAutomatic(List.of("off", "silent"), TranscriptionRequester.ON_OPEN, REPORTER)).isEqualTo(1);

            assertThat(fixture.jobs.findByClip("off")).singleElement().satisfies(job -> {
                assertThat(job.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
                assertThat(job.requestedBy()).isEqualTo(TranscriptionRequester.ON_OPEN);
                assertThat(job.attempts()).isZero();
                assertThat(job.errorCode()).isNull();
            });
            assertThat(fixture.jobs.findByClip("silent").getFirst().status()).isEqualTo(TranscriptionJobStatus.SKIPPED);
        }
    }

    private static VoiceTranscript transcript(int track, boolean fullTrack) {
        return new VoiceTranscript("clip", track, "speaches", "whisper", "en", true, true, false, fullTrack,
            List.of(new TranscriptLine(0, 0, 500, "words", 0.1, false, false)), NOW);
    }

    @SqlContractTest
    void anUnfinishedClipCannotBeTranscribed(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Fixture fixture = new Fixture(database);
            fixture.pending("clip");

            BaseApplicationException refusal = assertThrows(BaseApplicationException.class,
                () -> fixture.service.requestManual("clip", STAFF, false));
            assertThat(refusal.getMachineCode()).isEqualTo(TranscriptionFailures.TRANSCRIPTION_CLIP_NOT_READY);
        }
    }

    private static final class Fixture {
        private final SqlTestDatabase database;
        private final JooqVoiceClipRepository clips;
        private final JooqTranscriptionJobRepository jobs;
        private final JooqVoiceTranscriptRepository transcripts;
        private final TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
        private final TranscriptionJobs service;

        private Fixture(SqlTestDatabase database) {
            this.database = database;
            clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            jobs = new JooqTranscriptionJobRepository(database.dsl(), database.insertIfAbsent());
            transcripts = new JooqVoiceTranscriptRepository(database.dsl(), database.upserts(), database.jsonColumns());
            TranscriptionConnection connection = new TranscriptionConnection(TranscriptionFixtures.CATALOG.find("speaches").orElseThrow(),
                URI.create("http://127.0.0.1:9/v1"), null, "whisper", List.of());
            when(settings.usable()).thenReturn(Optional.of(connection));
            when(settings.settings()).thenReturn(TranscriptionSettings.EMPTY);
            service = new TranscriptionJobs(jobs, clips, transcripts, settings, database.unitOfWork(), database.clock());
        }

        private void pending(String id) {
            database.unitOfWork().write(() -> clips.insert(JooqTranscriptionJobRepositoryContractTest.clip(id)));
        }

        private void skip(String clipId, String errorCode) {
            TranscriptionJob queued = jobs.findByClip(clipId).getFirst();
            database.unitOfWork().write(() -> {
                jobs.claim(queued, NOW.plusSeconds(300), NOW);
                jobs.finish(queued.id(), 1, new TranscriptionJobRepository.Settlement(TranscriptionJobStatus.SKIPPED, null, null, errorCode,
                    0), NOW);
            });
        }

        private void complete(String id) {
            MediaUploadClaim claim = new MediaUploadClaim(id, NOW.plusSeconds(120));
            database.unitOfWork().write(() -> {
                clips.insert(JooqTranscriptionJobRepositoryContractTest.clip(id));
                clips.claimUpload(claim, NOW);
                clips.completeUpload(claim, new UploadedFile("modl_instance/voice/" + id + ".modlvoice", 900),
                    new ValidatedVoiceClip("a".repeat(64), NOW.minusMillis(2_000), 2_000, 1, List.of(
                        new VoiceClipSpeaker(0, TARGET, VoiceSpeakerRole.TARGET, 400),
                        new VoiceClipSpeaker(1, REPORTER, VoiceSpeakerRole.REPORTER, 400)), null));
            });
        }
    }
}
