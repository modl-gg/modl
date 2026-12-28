package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.longThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.UsageCeiling;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageMetric;
import gg.modl.backend.ai.capability.UsageRefusal;
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.LocalAiServer;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.audio.AudioDecodeException;
import gg.modl.backend.transcription.audio.OpusToWav;
import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.backend.transcription.job.TranscriptionJobRepository.Settlement;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.settings.TranscriptionSettings;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.settings.TranscriptionUsageLimits;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.transcription.transcript.VoiceTranscriptRepository;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class TranscriptionJobRunnerTest {
    private static final Instant NOW = Instant.parse("2026-06-15T14:00:00Z");
    private static final Server SERVER = TestServers.server("server", "owner@example.com");
    private static final String KEY = "modl_instance/voice/clip.modlvoice";
    private static final long TARGET_SPEECH_MS = 500;
    private static final long CLIP_LIMIT_MS = TranscriptionUsageLimits.DEFAULTS.maxMinutesPerClip() * 60_000L;
    private static final String ANSWER = "{\"text\":\"you are terrible\",\"language\":\"english\",\"segments\":[{\"start\":0.0,\"end\":0.4,"
        + "\"text\":\"you are terrible\",\"no_speech_prob\":0.05,\"avg_logprob\":-0.2}]}";

    private final byte[] archive = VoiceTestClips.twoSpeakers();
    private final VoiceClipRepository clips = mock(VoiceClipRepository.class);
    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
    private final TranscriptionUsage usage = mock(TranscriptionUsage.class);
    private final TranscriptionHintSource hints = mock(TranscriptionHintSource.class);
    private final TranscriptionJobRepository jobs = mock(TranscriptionJobRepository.class);
    private final VoiceTranscriptRepository transcripts = mock(VoiceTranscriptRepository.class);
    private final TranscriptionPauseNotice pause = mock(TranscriptionPauseNotice.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AIModerationSettingsService moderation = mock(AIModerationSettingsService.class);
    private final InstanceContext instance = mock(InstanceContext.class);
    private final UsageGuard.Admitted admitted = mock(UsageGuard.Admitted.class);
    private final AiConnectScopes scopes = new AiConnectScopes();
    private final OpusToWav decoder = new OpusToWav();
    private LocalAiServer server;
    private TranscriptionConnection connection;
    private TranscriptionJobRunner runner;

    @BeforeEach
    void start() throws Exception {
        server = LocalAiServer.start();
        connection = TranscriptionFixtures.connection("speaches", server, null, "whisper", List.of("en"));
        when(settings.usable()).thenReturn(Optional.of(connection));
        when(settings.settings()).thenReturn(TranscriptionSettings.EMPTY);
        when(instance.instance()).thenReturn(SERVER);
        when(moderation.getAIModerationSettings(SERVER)).thenReturn(mode(ReportTranscriptionMode.AUTO));
        when(clips.findById("clip")).thenReturn(Optional.of(clip()));
        when(clips.lockById("clip")).thenReturn(Optional.of(clip()));
        when(jobs.findById("job")).thenReturn(Optional.of(job(0, false)));
        when(storage.read(KEY)).thenAnswer(call -> new ByteArrayInputStream(archive));
        when(hints.hints(any(), any(), anyString())).thenReturn(List.of("Speaker0", "Speaker1", "survival"));
        when(jobs.renew(anyString(), anyInt(), anyLong(), any(), any())).thenReturn(true);
        when(jobs.finish(anyString(), anyInt(), any(), any())).thenReturn(true);
        when(jobs.retryLater(anyString(), anyInt(), anyBoolean(), anyString(), anyLong(), any(), any())).thenReturn(true);
        when(usage.admit(any(), any(), anyLong())).thenReturn(new UsageGuard.Admission(admitted, null, false, null));
        runner = runnerWith(new TranscriptionAudioPreparer(decoder));
    }

    private TranscriptionJobRunner runnerWith(TranscriptionAudioPreparer preparer) {
        return runnerWith(preparer, pause);
    }

    private TranscriptionJobRunner runnerWith(TranscriptionAudioPreparer preparer, TranscriptionPauseNotice notice) {
        return new TranscriptionJobRunner(clips, storage, settings, usage, TranscriptionFixtures.clients(scopes), preparer, hints, jobs,
            transcripts, notice, new AutomaticTranscription(moderation, instance), events, new ImmediateUnitOfWork(),
            Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void stop() {
        server.close();
        decoder.destroy();
    }

    @Test
    void theTargetTrackIsTranscribedChargedBySubmittedSpeechAndQueuesTheContextTracks() {
        server.json("/v1/audio/transcriptions", 200, ANSWER);

        runner.run(job(0, false));

        verify(usage).admit(TranscriptionLane.REPORT, connection.provider(), TARGET_SPEECH_MS);
        verify(admitted).spent(TranscriptionUsage.requestCharge(connection.provider(), TARGET_SPEECH_MS));
        ArgumentCaptor<VoiceTranscript> saved = ArgumentCaptor.forClass(VoiceTranscript.class);
        verify(transcripts).save(saved.capture());
        assertThat(saved.getValue().lines()).extracting(TranscriptLine::text).containsExactly("you are terrible");
        assertThat(saved.getValue().lines().getFirst().startMs()).isGreaterThanOrEqualTo(200);
        assertThat(saved.getValue().language()).isEqualTo("en");
        ArgumentCaptor<Settlement> settlement = ArgumentCaptor.forClass(Settlement.class);
        verify(jobs).finish(eq("job"), eq(1), settlement.capture(), eq(NOW));
        assertThat(settlement.getValue().status()).isEqualTo(TranscriptionJobStatus.DONE);
        assertThat(settlement.getValue().newlySubmittedMs()).isEqualTo(TARGET_SPEECH_MS);
        ArgumentCaptor<TranscriptionJob> followUp = ArgumentCaptor.forClass(TranscriptionJob.class);
        verify(jobs).enqueue(followUp.capture());
        assertThat(followUp.getValue().trackIndex()).isEqualTo(1);
        assertThat(followUp.getValue().fullTrack()).isFalse();
        verify(admitted).succeeded();
        verify(events).publishEvent(new ClipTranscribed("clip", 0, true));
    }

    @Test
    void aJobWhoseAttemptsRanOutFailsThroughTheOneSettlementAndAnnouncesIt() {
        TranscriptionJob spent = job(1, false).toBuilder().attempts(TranscriptionJob.MAX_ATTEMPTS).provider("speaches").model("whisper")
            .submittedMs(400).build();

        runner.exhausted(spent);

        ArgumentCaptor<Settlement> settlement = ArgumentCaptor.forClass(Settlement.class);
        verify(jobs).finish(eq("job"), eq(TranscriptionJob.MAX_ATTEMPTS), settlement.capture(), eq(NOW));
        assertThat(settlement.getValue().status()).isEqualTo(TranscriptionJobStatus.FAILED);
        assertThat(settlement.getValue().errorCode()).isEqualTo(TranscriptionJobRunner.ATTEMPTS_EXHAUSTED);
        assertThat(settlement.getValue().provider()).isEqualTo("speaches");
        verify(events).publishEvent(new ClipTranscribed("clip", 1, false));
    }

    @Test
    void aProviderFailureRefundsTheChargeAndRetriesLater() {
        server.json("/v1/audio/transcriptions", 500, "{\"error\":{\"message\":\"down\"}}");

        runner.run(job(0, false));

        verify(admitted).failed(AiFailureKind.PROVIDER_ERROR, targetCharge());
        verify(admitted, never()).succeeded();
        verify(transcripts, never()).save(any());
        verify(jobs).retryLater(eq("job"), eq(1), eq(true), eq(AiFailureKind.PROVIDER_ERROR.name()), eq(0L),
            eq(NOW.plusSeconds(60)), eq(NOW));
    }

    @Test
    void anAnswerThatCannotBeReadIsChargedAndCountsTowardsTheClip() {
        server.json("/v1/audio/transcriptions", 200, "{\"result\":1}");

        runner.run(job(0, false));

        verify(admitted).failed(AiFailureKind.INVALID_RESPONSE, targetCharge());
        verify(jobs).retryLater("job", 1, true, AiFailureKind.INVALID_RESPONSE.name(), TARGET_SPEECH_MS, NOW.plusSeconds(60), NOW);
    }

    @Test
    void aProviderThatIsAwayOnTheLastAttemptIsWaitedForWithoutUsingIt() throws Exception {
        TranscriptionConnection away;
        try (LocalAiServer stopped = LocalAiServer.start()) {
            away = TranscriptionFixtures.connection("speaches", stopped, null, "whisper", List.of("en"));
        }
        when(settings.usable()).thenReturn(Optional.of(away));

        runner.run(job(0, false).toBuilder().attempts(TranscriptionJob.MAX_ATTEMPTS).build());

        verify(jobs).retryLater("job", TranscriptionJob.MAX_ATTEMPTS, false, AiFailureKind.CONNECT.name(), 0, NOW.plusSeconds(60), NOW);
        verify(jobs, never()).finish(anyString(), anyInt(), any(), any());
    }

    @Test
    void aRateLimitedJobWaitsAsLongAsTheProviderAsks() {
        server.on("/v1/audio/transcriptions", exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "120");
            LocalAiServer.respond(exchange, 429, "{\"error\":{\"message\":\"slow down\"}}");
        });

        runner.run(job(0, false));

        verify(jobs).retryLater("job", 1, false, AiFailureKind.RATE_LIMITED.name(), 0, NOW.plusSeconds(120), NOW);
    }

    @Test
    void aSkippedJobAStaffMemberWidenedMeanwhileRunsAgainInFullWithoutBeingAnnounced() {
        TranscriptionJob widened = job(1, true).toBuilder().requestedBy(TranscriptionRequester.STAFF).requestedById("staff-1").build();
        when(transcripts.findByClip("clip")).thenReturn(List.of());
        when(jobs.findById("job")).thenReturn(Optional.of(widened));
        when(jobs.requeue(anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);

        runner.run(job(1, false));

        verify(jobs).finish(eq("job"), eq(1), any(), eq(NOW));
        verify(jobs).requeue("job", TranscriptionRequester.STAFF, "staff-1", true, NOW);
        verifyNoInteractions(events);
    }

    @Test
    void anAutomaticJobAStaffMemberTookOverIsNotLeftSkippedWhenReportTranscriptionIsOff() {
        when(moderation.getAIModerationSettings(SERVER)).thenReturn(mode(ReportTranscriptionMode.OFF));
        when(jobs.findById("job")).thenReturn(Optional.of(job(0, false).toBuilder().requestedBy(TranscriptionRequester.STAFF)
            .requestedById("staff-1").build()));
        when(jobs.requeue(anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);

        runner.run(job(0, false));

        verify(jobs).requeue("job", TranscriptionRequester.STAFF, "staff-1", false, NOW);
        verifyNoInteractions(events, storage);
    }

    private UsageUnit.AudioSeconds targetCharge() {
        return TranscriptionUsage.requestCharge(connection.provider(), TARGET_SPEECH_MS);
    }

    @Test
    void aBusyDecoderRetriesWithoutUsingAnAttemptOrTouchingTheProviderBreaker() throws Exception {
        runnerWith(decoderFailing(AiFailureKind.BUSY)).run(job(0, false));

        assertThat(server.requests()).isEmpty();
        verify(admitted).released();
        verify(admitted, never()).failed(any(), any());
        verify(jobs).retryLater(eq("job"), eq(1), eq(false), eq(TranscriptionJobRunner.DECODER_BUSY), eq(0L), eq(NOW.plusSeconds(60)),
            eq(NOW));
        verify(jobs, never()).finish(anyString(), anyInt(), any(), any());
    }

    @Test
    void aDecodeTimeoutRetriesWithAnAttemptAndLeavesTheProviderBreakerAlone() throws Exception {
        runnerWith(decoderFailing(AiFailureKind.TIMEOUT)).run(job(0, false));

        verify(admitted).released();
        verify(admitted, never()).failed(any(), any());
        verify(pause, never()).paused(any());
        verify(jobs).retryLater(eq("job"), eq(1), eq(true), eq(TranscriptionJobRunner.DECODE_TIMEOUT), eq(0L), any(), eq(NOW));
    }

    @Test
    void invalidAudioFailsTheTrackWithoutTouchingTheProviderBreaker() throws Exception {
        runnerWith(decoderFailing(AiFailureKind.INVALID_REQUEST)).run(job(0, false));

        verify(admitted).released();
        verify(admitted, never()).failed(any(), any());
        ArgumentCaptor<Settlement> settlement = ArgumentCaptor.forClass(Settlement.class);
        verify(jobs).finish(eq("job"), eq(1), settlement.capture(), eq(NOW));
        assertThat(settlement.getValue().status()).isEqualTo(TranscriptionJobStatus.FAILED);
        assertThat(settlement.getValue().errorCode()).isEqualTo(TranscriptionJobRunner.AUDIO_INVALID);
        verify(jobs, never()).enqueue(any());
    }

    private static TranscriptionAudioPreparer decoderFailing(AiFailureKind kind) throws AudioDecodeException {
        TranscriptionAudioPreparer preparer = mock(TranscriptionAudioPreparer.class);
        when(preparer.prepare(any(), any(), anyLong(), anyString())).thenThrow(new AudioDecodeException(kind));
        return preparer;
    }

    @Test
    void aRefusedAuthenticationPausesWithoutUsingAnAttempt() {
        server.json("/v1/audio/transcriptions", 401, "{\"error\":{\"message\":\"bad key\"}}");

        runner.run(job(0, false));

        verify(admitted).failed(AiFailureKind.AUTH, targetCharge());
        verify(pause).paused(TranscriptionPauseNotice.CONFIGURATION);
        verify(jobs).retryLater(eq("job"), eq(1), eq(false), eq(AiFailureKind.AUTH.name()), eq(0L), any(), eq(NOW));
    }

    @Test
    void aRefusedKeyIsAnnouncedOnceUntilTranscriptionResumes() {
        OperatorNotice console = mock(OperatorNotice.class);
        TranscriptionPauseNotice notice = new TranscriptionPauseNotice(console);
        TranscriptionJobRunner announcing = runnerWith(new TranscriptionAudioPreparer(decoder), notice);
        UsageGuard.Admission granted = new UsageGuard.Admission(admitted, null, false, null);
        UsageGuard.Admission paused = new UsageGuard.Admission(null, AiFailureKind.BUSY, true, null);
        when(usage.admit(any(), any(), anyLong())).thenReturn(granted, paused, granted, granted);
        when(admitted.failed(AiFailureKind.AUTH, targetCharge())).thenReturn(true);
        server.json("/v1/audio/transcriptions", 401, "{\"error\":{\"message\":\"bad key\"}}");

        announcing.run(job(0, false));
        announcing.run(job(0, false));
        announcing.run(job(0, false));

        verify(console, times(1)).publish(TranscriptionPauseNotice.PAUSED, TranscriptionPauseNotice.CONFIGURATION);
        verifyNoMoreInteractions(console);
        verify(jobs).retryLater(eq("job"), eq(1), eq(false), eq(AiFailureKind.BUSY.name()), eq(0L),
            eq(NOW.plus(TranscriptionJobRunner.PAUSED_BACKOFF)), eq(NOW));

        notice.resumed();
        announcing.run(job(0, false));

        verify(console, times(2)).publish(TranscriptionPauseNotice.PAUSED, TranscriptionPauseNotice.CONFIGURATION);
    }

    @Test
    void anAutomaticJobIsSkippedUnreadOnceReportTranscriptionIsOff() {
        when(moderation.getAIModerationSettings(SERVER)).thenReturn(mode(ReportTranscriptionMode.OFF));

        runner.run(job(0, false));

        verifyNoInteractions(storage, usage);
        assertThat(server.requests()).isEmpty();
        assertSkippedWhileOff();
        verify(events).publishEvent(new ClipTranscribed("clip", 0, false));
    }

    @Test
    void anAutomaticJobStopsBeforeItsRequestWhenReportTranscriptionIsTurnedOffMeanwhile() {
        when(moderation.getAIModerationSettings(SERVER)).thenReturn(mode(ReportTranscriptionMode.AUTO), mode(ReportTranscriptionMode.OFF));

        runner.run(job(0, false));

        verify(usage).admit(any(), any(), anyLong());
        verify(admitted).released();
        assertThat(server.requests()).isEmpty();
        assertSkippedWhileOff();
    }

    @Test
    void aStaffRequestRunsWhileReportTranscriptionIsOff() {
        when(moderation.getAIModerationSettings(SERVER)).thenReturn(mode(ReportTranscriptionMode.OFF));
        server.json("/v1/audio/transcriptions", 200, ANSWER);

        runner.run(job(0, false).toBuilder().requestedBy(TranscriptionRequester.STAFF).requestedById("staff-1").build());

        verify(transcripts).save(any());
        verify(admitted).succeeded();
    }

    private void assertSkippedWhileOff() {
        ArgumentCaptor<Settlement> settlement = ArgumentCaptor.forClass(Settlement.class);
        verify(jobs).finish(eq("job"), eq(1), settlement.capture(), eq(NOW));
        assertThat(settlement.getValue().status()).isEqualTo(TranscriptionJobStatus.SKIPPED);
        assertThat(settlement.getValue().errorCode()).isEqualTo(TranscriptionJob.TRANSCRIPTION_OFF);
        assertThat(settlement.getValue().newlySubmittedMs()).isZero();
        verify(jobs, never()).enqueue(any());
    }

    private static AIModerationSettings mode(ReportTranscriptionMode mode) {
        return AIModerationSettings.builder().reportTranscription(mode).build();
    }

    @Test
    void anExhaustedBudgetPausesTheJobUntilItResetsAndSendsNothing() {
        UsageRefusal budget = new UsageRefusal(UsageCeiling.perHour(UsageMetric.AUDIO_SECONDS, 60), NOW.plusSeconds(600));
        when(usage.admit(any(), any(), anyLong())).thenReturn(new UsageGuard.Admission(null, AiFailureKind.HOURLY_BUDGET, false, budget));

        runner.run(job(0, false));

        assertThat(server.requests()).isEmpty();
        verify(pause).paused(TranscriptionPauseNotice.BUDGET);
        verify(jobs).retryLater(eq("job"), eq(1), eq(false), anyString(), eq(0L), eq(NOW.plusSeconds(600)), eq(NOW));
    }

    @Test
    void aTrackLongerThanTheWholeLimitIsSkippedInsteadOfWaitingForever() {
        when(usage.exceedsLimits(TranscriptionLane.REPORT, connection.provider(), TARGET_SPEECH_MS)).thenReturn(true);

        runner.run(job(0, false));

        assertThat(server.requests()).isEmpty();
        verify(usage, never()).admit(any(), any(), anyLong());
        ArgumentCaptor<Settlement> settlement = ArgumentCaptor.forClass(Settlement.class);
        verify(jobs).finish(eq("job"), eq(1), settlement.capture(), eq(NOW));
        assertThat(settlement.getValue().status()).isEqualTo(TranscriptionJobStatus.SKIPPED);
        assertThat(settlement.getValue().errorCode()).isEqualTo(TranscriptionJobRunner.USAGE_LIMIT);
    }

    @Test
    void anAnswerForAnArchiveReplacedMeanwhileIsDroppedAndTheJobRunsAgain() {
        server.json("/v1/audio/transcriptions", 200, ANSWER);
        when(clips.lockById("clip")).thenReturn(Optional.of(clip().toBuilder().storageKey("modl_instance/voice/purged.modlvoice").build()));

        runner.run(job(0, false));

        verify(jobs).retryLater("job", 1, false, TranscriptionJobRunner.ARCHIVE_REPLACED, TARGET_SPEECH_MS, NOW, NOW);
        verify(jobs, never()).finish(anyString(), anyInt(), any(), any());
        verify(jobs, never()).enqueue(any());
        verify(transcripts, never()).save(any());
        verify(admitted, never()).succeeded();
        verifyNoInteractions(events);
    }

    @Test
    void anArchiveThatCannotBeReadCostsAnAttemptOnlyWhileItIsStillTheClips() {
        when(storage.read(KEY)).thenThrow(new IllegalStateException("gone"));

        runner.run(job(0, false));
        verify(jobs).retryLater(eq("job"), eq(1), eq(true), eq(TranscriptionJobRunner.STORAGE_UNAVAILABLE), eq(0L), any(), eq(NOW));

        when(clips.lockById("clip")).thenReturn(Optional.of(clip().toBuilder().storageKey("modl_instance/voice/purged.modlvoice").build()));
        runner.run(job(0, false));
        verify(jobs).retryLater("job", 1, false, TranscriptionJobRunner.ARCHIVE_REPLACED, 0, NOW, NOW);
    }

    @Test
    void aJobWhoseTrackMovedBeforeItsClipWasReadRunsAgainInsteadOfSettling() {
        when(jobs.findById("job")).thenReturn(Optional.of(job(1, false)));

        runner.run(job(2, false));

        assertThat(server.requests()).isEmpty();
        verify(jobs).retryLater("job", 1, false, TranscriptionJobRunner.ARCHIVE_REPLACED, 0, NOW, NOW);
        verify(jobs, never()).finish(anyString(), anyInt(), any(), any());
    }

    @Test
    void aContextTrackIsSentOnlyNearTheTargetsSpeech() {
        server.json("/v1/audio/transcriptions", 200, ANSWER);
        when(jobs.findById("job")).thenReturn(Optional.of(job(1, false)));
        when(transcripts.findByClip("clip")).thenReturn(List.of(new VoiceTranscript("clip", 0, "speaches", "whisper", "en", true, true,
            false, true, List.of(new TranscriptLine(0, 200, 600, "you are terrible", 0.05, false, false)), NOW)));

        runner.run(job(1, false));

        verify(usage).admit(eq(TranscriptionLane.REPORT), any(), longThat(sentMs -> sentMs > 0 && sentMs <= TARGET_SPEECH_MS));
        verify(jobs, never()).enqueue(any());
    }

    @Test
    void aContextTrackWithoutTargetSpeechIsSkippedUnsent() {
        when(transcripts.findByClip("clip")).thenReturn(List.of());
        when(jobs.findById("job")).thenReturn(Optional.of(job(1, false)));

        runner.run(job(1, false));

        assertThat(server.requests()).isEmpty();
        verify(usage, never()).admit(any(), any(), anyLong());
        ArgumentCaptor<Settlement> settlement = ArgumentCaptor.forClass(Settlement.class);
        verify(jobs).finish(eq("job"), eq(1), settlement.capture(), eq(NOW));
        assertThat(settlement.getValue().status()).isEqualTo(TranscriptionJobStatus.SKIPPED);
        assertThat(settlement.getValue().errorCode()).isEqualTo(TranscriptionJobRunner.NO_SPEECH);
    }

    @Test
    void withoutAReadyProviderTheJobWaitsWithoutUsingAnAttempt() {
        when(settings.usable()).thenReturn(Optional.empty());

        runner.run(job(0, false));

        verify(pause).paused(TranscriptionPauseNotice.NOT_READY);
        verify(jobs).retryLater(eq("job"), eq(1), eq(false), eq(TranscriptionJobRunner.NOT_READY), eq(0L), any(), eq(NOW));
    }

    @Test
    void aJobWhoseLeaseWasLostStopsWithoutRecording() {
        server.json("/v1/audio/transcriptions", 200, ANSWER);
        when(jobs.renew(anyString(), anyInt(), anyLong(), any(), any())).thenReturn(false);

        runner.run(job(0, false));

        assertThat(server.requests()).isEmpty();
        verify(transcripts, never()).save(any());
        verify(admitted, never()).succeeded();
    }

    @Test
    void aTrackThatFitsOnlyWithoutTheTracksSentRightNowWaitsWithoutUsingAnAttempt() {
        when(jobs.reservedForClip("clip")).thenReturn(CLIP_LIMIT_MS - TARGET_SPEECH_MS + 1);

        runner.run(job(0, false));

        assertThat(server.requests()).isEmpty();
        verify(admitted).released();
        verify(jobs, never()).renew(anyString(), anyInt(), anyLong(), any(), any());
        verify(jobs).retryLater("job", 1, false, TranscriptionJobRunner.CLIP_BUSY, 0L, NOW.plus(TranscriptionJobRunner.RETRY_BACKOFF), NOW);
    }

    @Test
    void aTrackThatNoLongerFitsWhenItsSpeechIsReservedIsSkippedUnsent() {
        when(jobs.submittedForClip("clip")).thenReturn(0L, CLIP_LIMIT_MS);

        runner.run(job(0, false));

        assertThat(server.requests()).isEmpty();
        verify(admitted).released();
        ArgumentCaptor<Settlement> settlement = ArgumentCaptor.forClass(Settlement.class);
        verify(jobs).finish(eq("job"), eq(1), settlement.capture(), eq(NOW));
        assertThat(settlement.getValue().errorCode()).isEqualTo(TranscriptionJobRunner.CLIP_LIMIT);
    }

    private static TranscriptionJob job(int track, boolean fullTrack) {
        return TranscriptionJob.builder()
            .id("job")
            .clipId("clip")
            .trackIndex(track)
            .lane(TranscriptionLane.REPORT)
            .status(TranscriptionJobStatus.RUNNING)
            .attempts(1)
            .requestedBy(TranscriptionRequester.REPORT)
            .fullTrack(fullTrack)
            .requestedAt(NOW)
            .createdAt(NOW)
            .updatedAt(NOW)
            .build();
    }

    private VoiceClip clip() {
        return VoiceClip.builder()
            .id("clip")
            .targetUuid(VoiceTestClips.TARGET)
            .serverName("survival")
            .storageKey(KEY)
            .fileSize(archive.length)
            .durationMs(2_000)
            .trackCount(2)
            .status(MediaStatus.COMPLETE)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW)
            .build();
    }
}
