package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.LocalAiServer;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.audio.OpusToWav;
import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.backend.transcription.settings.TranscriptionSettings;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.transcript.JooqVoiceTranscriptRepository;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.TranscriptTrackRemapper;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import gg.modl.backend.voice.repository.VoiceArchiveSwap;
import gg.modl.backend.voice.service.VoiceArchives.ReducedArchive;
import gg.modl.backend.voice.service.VoiceArchives.RewrittenArchive;
import gg.modl.backend.voice.service.VoiceArchives;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;

class TranscriptionJobRunnerContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String KEY = "modl_instance/voice/clip.modlvoice";
    private static final String PURGED_KEY = "modl_instance/voice/purged.modlvoice";
    private static final String ANSWER = "{\"text\":\"you are terrible\",\"language\":\"english\",\"segments\":[{\"start\":0.0,\"end\":0.4,"
        + "\"text\":\"you are terrible\",\"no_speech_prob\":0.05,\"avg_logprob\":-0.2}]}";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aTranscriptIsRecordedOnceWhenItsUnitRunsAgain(DialectTarget target) throws IOException {
        RetryInjection retries = new RetryInjection();
        byte[] archive = VoiceTestClips.twoSpeakers();
        OpusToWav decoder = new OpusToWav();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, retries);
             LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 200, ANSWER);
            JooqVoiceClipRepository clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            JooqTranscriptionJobRepository jobs = new JooqTranscriptionJobRepository(database.dsl(), database.insertIfAbsent());
            JooqVoiceTranscriptRepository transcripts = new JooqVoiceTranscriptRepository(database.dsl(), database.upserts(),
                database.jsonColumns());
            completeClip(database, clips, archive.length, VoiceArchives.speakersOf(VoiceArchives.scan(archive).manifest()));
            TranscriptionJob queued = TranscriptionJobs.queued("job", "clip", 0, TranscriptionLane.REPORT, TranscriptionRequester.REPORT,
                null, false, NOW);
            database.unitOfWork().write(() -> jobs.enqueue(queued));
            database.unitOfWork().write(() -> jobs.claim(queued, NOW.plus(TranscriptionJobRunner.LEASE), NOW));

            ObjectStorage storage = mock(ObjectStorage.class);
            when(storage.read(KEY)).thenAnswer(call -> new ByteArrayInputStream(archive));
            ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
            TranscriptionJobRunner runner = runner(database, server, decoder, clips, jobs, transcripts, storage, events);
            int before = retries.injected();

            runner.run(queued.toBuilder().attempts(1).status(TranscriptionJobStatus.RUNNING).build());

            assertThat(retries.injected()).isGreaterThan(before);
            assertThat(transcripts.findByClip("clip")).singleElement().satisfies(transcript -> {
                assertThat(transcript.lines()).extracting(TranscriptLine::text).containsExactly("you are terrible");
                assertThat(transcript.fullTrack()).isTrue();
            });
            assertThat(jobs.findById("job").orElseThrow().status()).isEqualTo(TranscriptionJobStatus.DONE);
            assertThat(jobs.findByClip("clip")).extracting(TranscriptionJob::trackIndex).containsExactlyInAnyOrder(0, 1);
            verify(events, times(1)).publishEvent(new ClipTranscribed("clip", 0, true));
        } finally {
            decoder.destroy();
        }
    }

    @SqlContractTest
    void wordsHeardWhileTheClipIsRewrittenAreNeverStoredUnderAnotherSpeaker(DialectTarget target) throws IOException {
        byte[] archive = VoiceTestClips.twoBystanders();
        ReducedArchive reduced = VoiceArchives.without(archive, VoiceTestClips.REPORTER).orElseThrow();
        RewrittenArchive purged = reduced.archive();
        List<VoiceClipSpeaker> speakers = VoiceArchives.speakersOf(VoiceArchives.scan(archive).manifest());
        OpusToWav decoder = new OpusToWav();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory);
             LocalAiServer server = LocalAiServer.start()) {
            JooqVoiceClipRepository clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            JooqTranscriptionJobRepository jobs = new JooqTranscriptionJobRepository(database.dsl(), database.insertIfAbsent());
            JooqVoiceTranscriptRepository transcripts = new JooqVoiceTranscriptRepository(database.dsl(), database.upserts(),
                database.jsonColumns());
            TranscriptTrackRemapper remapper = new TranscriptTrackRemapper(transcripts, jobs);
            completeClip(database, clips, archive.length, speakers);
            VoiceArchiveSwap swap = new VoiceArchiveSwap("clip", KEY, PURGED_KEY, purged.size(), purged.sha256(), purged.durationMs(),
                purged.speakers(), null, null);
            server.on("/v1/audio/transcriptions", exchange -> {
                database.unitOfWork().write(() -> {
                    if (clips.swapArchive(swap)) {
                        remapper.tracksRewritten("clip", reduced.remap());
                    }
                });
                LocalAiServer.respond(exchange, 200, ANSWER);
            });
            ObjectStorage storage = mock(ObjectStorage.class);
            when(storage.read(KEY)).thenAnswer(call -> new ByteArrayInputStream(archive));
            when(storage.read(PURGED_KEY)).thenAnswer(call -> purged.open());
            ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
            TranscriptionJobRunner runner = runner(database, server, decoder, clips, jobs, transcripts, storage, events);
            database.unitOfWork().write(() -> jobs.enqueue(TranscriptionJobs.queued("job", "clip", 2, TranscriptionLane.REPORT,
                TranscriptionRequester.STAFF, "staff-1", true, NOW)));

            runner.run(claimed(database, jobs));

            assertThat(transcripts.findByClip("clip")).isEmpty();
            assertThat(jobs.findByClip("clip")).singleElement().satisfies(job -> {
                assertThat(job.trackIndex()).isEqualTo(1);
                assertThat(job.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
                assertThat(job.attempts()).isZero();
                assertThat(job.errorCode()).isEqualTo(TranscriptionJobRunner.ARCHIVE_REPLACED);
            });
            verifyNoInteractions(events);

            runner.run(claimed(database, jobs));

            assertThat(transcripts.findByClip("clip")).singleElement()
                .satisfies(transcript -> assertThat(transcript.trackIndex()).isEqualTo(1));
            assertThat(clips.speakers("clip").get(1).speakerUuid()).isEqualTo(speakers.get(2).speakerUuid());
            verify(events, times(1)).publishEvent(new ClipTranscribed("clip", 1, true));
        } finally {
            decoder.destroy();
        }
    }

    @SqlContractTest
    void aContextTrackWaitsUntilEveryTargetTrackIsTranscribed(DialectTarget target) throws IOException {
        byte[] archive = VoiceTestClips.targetInMonoAndStereo();
        OpusToWav decoder = new OpusToWav();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory);
             LocalAiServer server = LocalAiServer.start()) {
            server.json("/v1/audio/transcriptions", 200, ANSWER);
            JooqVoiceClipRepository clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            JooqTranscriptionJobRepository jobs = new JooqTranscriptionJobRepository(database.dsl(), database.insertIfAbsent());
            JooqVoiceTranscriptRepository transcripts = new JooqVoiceTranscriptRepository(database.dsl(), database.upserts(),
                database.jsonColumns());
            completeClip(database, clips, archive.length, VoiceArchives.speakersOf(VoiceArchives.scan(archive).manifest()));
            ObjectStorage storage = mock(ObjectStorage.class);
            when(storage.read(KEY)).thenAnswer(call -> new ByteArrayInputStream(archive));
            TranscriptionJobRunner runner = runner(database, server, decoder, clips, jobs, transcripts, storage,
                mock(ApplicationEventPublisher.class));
            database.unitOfWork().write(() -> {
                jobs.enqueue(automatic("mono", 0));
                jobs.enqueue(automatic("stereo", 2));
            });

            runner.run(claimed(database, jobs, "mono"));

            assertThat(jobs.findByClip("clip")).extracting(TranscriptionJob::trackIndex).containsExactlyInAnyOrder(0, 1, 2);
            String context = jobs.findByClip("clip").stream().filter(job -> job.trackIndex() == 1).findFirst().orElseThrow().id();

            runner.run(claimed(database, jobs, context));

            assertThat(jobs.findById(context).orElseThrow()).satisfies(job -> {
                assertThat(job.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
                assertThat(job.attempts()).isZero();
                assertThat(job.errorCode()).isEqualTo(TranscriptionJobRunner.TARGET_PENDING);
            });
            assertThat(jobs.findById("stereo").orElseThrow().status()).isEqualTo(TranscriptionJobStatus.QUEUED);

            runner.run(claimed(database, jobs, "stereo"));
            database.clock().advance(TranscriptionJobRunner.RETRY_BACKOFF);
            runner.run(claimed(database, jobs, context));

            assertThat(jobs.findById(context).orElseThrow().status().settled()).isTrue();
            assertThat(jobs.findByClip("clip")).hasSize(3);
        } finally {
            decoder.destroy();
        }
    }

    @SqlContractTest
    void aContextTrackWidenedWhileItIsTranscribedKeepsItsPartialTranscriptAndRunsAgainInFull(DialectTarget target) throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();
        OpusToWav decoder = new OpusToWav();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory);
             LocalAiServer server = LocalAiServer.start()) {
            JooqVoiceClipRepository clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
            JooqTranscriptionJobRepository jobs = new JooqTranscriptionJobRepository(database.dsl(), database.insertIfAbsent());
            JooqVoiceTranscriptRepository transcripts = new JooqVoiceTranscriptRepository(database.dsl(), database.upserts(),
                database.jsonColumns());
            completeClip(database, clips, archive.length, VoiceArchives.speakersOf(VoiceArchives.scan(archive).manifest()));
            AtomicReference<String> widened = new AtomicReference<>();
            server.on("/v1/audio/transcriptions", exchange -> {
                String jobId = widened.getAndSet(null);
                if (jobId != null) {
                    database.unitOfWork().write(() -> jobs.adopt(jobId, "staff-1", true, NOW));
                }
                LocalAiServer.respond(exchange, 200, ANSWER);
            });
            ObjectStorage storage = mock(ObjectStorage.class);
            when(storage.read(KEY)).thenAnswer(call -> new ByteArrayInputStream(archive));
            TranscriptionJobRunner runner = runner(database, server, decoder, clips, jobs, transcripts, storage,
                mock(ApplicationEventPublisher.class));
            database.unitOfWork().write(() -> jobs.enqueue(automatic("target", 0)));
            runner.run(claimed(database, jobs, "target"));
            String context = jobs.findByClip("clip").stream().filter(job -> job.trackIndex() == 1).findFirst().orElseThrow().id();
            widened.set(context);

            runner.run(claimed(database, jobs, context));

            assertThat(transcripts.transcribedTracks(List.of("clip")).get("clip")).containsEntry(1, false);
            assertThat(jobs.findById(context).orElseThrow()).satisfies(job -> {
                assertThat(job.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
                assertThat(job.fullTrack()).isTrue();
                assertThat(job.requestedBy()).isEqualTo(TranscriptionRequester.STAFF);
                assertThat(job.requestedById()).isEqualTo("staff-1");
                assertThat(job.attempts()).isZero();
            });

            runner.run(claimed(database, jobs, context));

            assertThat(transcripts.transcribedTracks(List.of("clip")).get("clip")).containsEntry(1, true);
            assertThat(jobs.findById(context).orElseThrow().status()).isEqualTo(TranscriptionJobStatus.DONE);
        } finally {
            decoder.destroy();
        }
    }

    private static TranscriptionJob automatic(String id, int trackIndex) {
        return TranscriptionJobs.queued(id, "clip", trackIndex, TranscriptionLane.REPORT, TranscriptionRequester.REPORT, null, false, NOW);
    }

    private static TranscriptionJob claimed(SqlTestDatabase database, JooqTranscriptionJobRepository jobs, String id) {
        TranscriptionJob candidate = jobs.findById(id).orElseThrow();
        Instant now = database.clock().instant();
        assertThat(database.unitOfWork().write(() -> jobs.claim(candidate, now.plus(TranscriptionJobRunner.LEASE), now))).isTrue();
        return jobs.findById(id).orElseThrow();
    }

    private static TranscriptionJob claimed(SqlTestDatabase database, JooqTranscriptionJobRepository jobs) {
        TranscriptionJob candidate = jobs.findClaimable(TranscriptionLane.REPORT, NOW, 1).getFirst();
        assertThat(database.unitOfWork().write(() -> jobs.claim(candidate, NOW.plus(TranscriptionJobRunner.LEASE), NOW))).isTrue();
        return jobs.findById(candidate.id()).orElseThrow();
    }

    private static TranscriptionJobRunner runner(SqlTestDatabase database, LocalAiServer server, OpusToWav decoder,
                                                 JooqVoiceClipRepository clips, JooqTranscriptionJobRepository jobs,
                                                 JooqVoiceTranscriptRepository transcripts, ObjectStorage storage,
                                                 ApplicationEventPublisher events) {
        TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
        when(settings.usable()).thenReturn(Optional.of(TranscriptionFixtures.connection("speaches", server, null, "whisper",
            List.of("en"))));
        when(settings.settings()).thenReturn(TranscriptionSettings.EMPTY);
        TranscriptionUsage usage = mock(TranscriptionUsage.class);
        when(usage.admit(any(), any(), anyLong())).thenReturn(new UsageGuard.Admission(mock(UsageGuard.Admitted.class), null, false,
            null));
        TranscriptionHintSource hints = mock(TranscriptionHintSource.class);
        when(hints.hints(any(), any(), anyString())).thenReturn(List.of());
        AutomaticTranscription automatic = mock(AutomaticTranscription.class);
        when(automatic.allows(any())).thenReturn(true);
        return new TranscriptionJobRunner(clips, storage, settings, usage, TranscriptionFixtures.clients(new AiConnectScopes()),
            new TranscriptionAudioPreparer(decoder), hints, jobs, transcripts, mock(TranscriptionPauseNotice.class), automatic,
            events, database.unitOfWork(), database.clock());
    }

    private static void completeClip(SqlTestDatabase database, JooqVoiceClipRepository clips, int size, List<VoiceClipSpeaker> speakers) {
        MediaUploadClaim claim = new MediaUploadClaim("clip", NOW.plusSeconds(120));
        database.unitOfWork().write(() -> {
            clips.insert(JooqTranscriptionJobRepositoryContractTest.clip("clip"));
            clips.claimUpload(claim, NOW);
            clips.completeUpload(claim, new UploadedFile(KEY, size), new ValidatedVoiceClip("a".repeat(64), NOW.minusMillis(2_000), 2_000, 1, speakers,
                null));
        });
    }
}
