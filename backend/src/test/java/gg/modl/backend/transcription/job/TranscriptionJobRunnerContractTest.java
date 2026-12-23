package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;

class TranscriptionJobRunnerContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String KEY = "modl_instance/voice/clip.modlvoice";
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
            completeClip(database, clips, archive.length);
            TranscriptionJob queued = TranscriptionJobs.queued("job", "clip", 0, TranscriptionLane.REPORT, TranscriptionRequester.REPORT,
                null, false, NOW);
            database.unitOfWork().write(() -> jobs.enqueue(queued));
            database.unitOfWork().write(() -> jobs.claim(queued, NOW.plus(TranscriptionJobRunner.LEASE), NOW));

            ObjectStorage storage = mock(ObjectStorage.class);
            when(storage.read(KEY)).thenAnswer(call -> new ByteArrayInputStream(archive));
            TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
            when(settings.usable()).thenReturn(Optional.of(TranscriptionFixtures.connection("speaches", server, null, "whisper",
                List.of("en"))));
            when(settings.settings()).thenReturn(TranscriptionSettings.EMPTY);
            TranscriptionUsage usage = mock(TranscriptionUsage.class);
            when(usage.admit(any(), any(), anyList())).thenReturn(new UsageGuard.Admission(mock(UsageGuard.Admitted.class), null, false,
                null));
            TranscriptionHintSource hints = mock(TranscriptionHintSource.class);
            when(hints.hints(any(), anyString())).thenReturn(List.of());
            ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
            TranscriptionJobRunner runner = new TranscriptionJobRunner(clips, storage, settings, usage,
                TranscriptionFixtures.clients(new AiConnectScopes()), new TranscriptionAudioPreparer(decoder), hints, jobs, transcripts,
                mock(TranscriptionPauseNotice.class), events, database.unitOfWork(), database.clock());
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

    private static void completeClip(SqlTestDatabase database, JooqVoiceClipRepository clips, int size) {
        MediaUploadClaim claim = new MediaUploadClaim("clip", NOW.plusSeconds(120));
        database.unitOfWork().write(() -> {
            clips.insert(JooqTranscriptionJobRepositoryContractTest.clip("clip"));
            clips.claimUpload(claim, NOW);
            clips.completeUpload(claim, new UploadedFile(KEY, size), new ValidatedVoiceClip("a".repeat(64), 2_000, 1, List.of(
                new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 400),
                new VoiceClipSpeaker(1, VoiceTestClips.REPORTER, VoiceSpeakerRole.REPORTER, 400)), null));
        });
    }
}
