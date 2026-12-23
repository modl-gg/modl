package gg.modl.backend.transcription.job;

import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageRefusal;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.transcription.audio.AudioDecodeException;
import gg.modl.backend.transcription.audio.AudioFormatException;
import gg.modl.backend.transcription.audio.SpeechOnlyRequestBuilder;
import gg.modl.backend.transcription.audio.SpeechRequest;
import gg.modl.backend.transcription.audio.SpeechSpans;
import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.backend.transcription.protocol.TranscriptSegments;
import gg.modl.backend.transcription.protocol.TranscriptSegments.Segment;
import gg.modl.backend.transcription.protocol.TranscriptionAudio;
import gg.modl.backend.transcription.protocol.TranscriptionClients;
import gg.modl.backend.transcription.protocol.TranscriptionRequest;
import gg.modl.backend.transcription.protocol.TranscriptionTimeouts;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionInput;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.transcription.transcript.VoiceTranscriptRepository;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoiceArchives;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.ArchiveEntry;
import gg.modl.voice.format.OffsetTable;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipFormat;
import gg.modl.voice.format.VoiceFormatException;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class TranscriptionJobRunner {
    public static final Duration LEASE = Duration.ofMinutes(5);
    static final Duration RETRY_BACKOFF = Duration.ofMinutes(1);
    static final Duration PAUSED_BACKOFF = Duration.ofMinutes(5);
    static final String CLIP_UNAVAILABLE = "CLIP_UNAVAILABLE";
    static final String TRACK_MISSING = "TRACK_MISSING";
    static final String AUDIO_INVALID = "AUDIO_INVALID";
    static final String NO_SPEECH = "NO_SPEECH";
    static final String CLIP_LIMIT = "CLIP_LIMIT";
    static final String STORAGE_UNAVAILABLE = "STORAGE_UNAVAILABLE";
    static final String NOT_READY = "NOT_READY";
    static final String INTERRUPTED = "INTERRUPTED";
    static final String ATTEMPTS_EXHAUSTED = "ATTEMPTS_EXHAUSTED";
    static final String DECODER_BUSY = "DECODER_BUSY";
    static final String DECODE_TIMEOUT = "DECODE_TIMEOUT";
    private static final Set<AiFailureKind> RETRIED = Set.copyOf(EnumSet.of(AiFailureKind.RATE_LIMITED, AiFailureKind.CONNECT,
        AiFailureKind.TLS, AiFailureKind.TIMEOUT, AiFailureKind.PROVIDER_ERROR, AiFailureKind.INVALID_RESPONSE, AiFailureKind.BUSY,
        AiFailureKind.REDIRECT));
    private static final Set<AiFailureKind> CONFIGURATION = Set.copyOf(EnumSet.of(AiFailureKind.AUTH, AiFailureKind.PERMISSION,
        AiFailureKind.QUOTA, AiFailureKind.MODEL_NOT_FOUND, AiFailureKind.BLOCKED_ADDRESS));

    private final VoiceClipRepository clips;
    private final ObjectStorage storage;
    private final TranscriptionSettingsService settings;
    private final TranscriptionUsage usage;
    private final TranscriptionClients clients;
    private final TranscriptionAudioPreparer preparer;
    private final TranscriptionHintSource hintSource;
    private final TranscriptionJobRepository jobs;
    private final VoiceTranscriptRepository transcripts;
    private final TranscriptionPauseNotice pause;
    private final ApplicationEventPublisher events;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public void run(TranscriptionJob job) {
        try {
            execute(job);
        } catch (RuntimeException e) {
            log.warn("Transcription job {} of voice clip {} failed: {}", job.id(), job.clipId(), e.getClass().getSimpleName());
            retry(job, true, INTERRUPTED, RETRY_BACKOFF);
        }
    }

    private void execute(TranscriptionJob job) {
        Optional<TranscriptionConnection> usable = settings.usable();
        if (usable.isEmpty()) {
            pause.paused(TranscriptionPauseNotice.NOT_READY);
            retry(job, false, NOT_READY, PAUSED_BACKOFF);
            return;
        }
        TranscriptionConnection connection = usable.get();
        Optional<VoiceClip> clip = unitOfWork.read(() -> clips.findById(job.clipId()));
        Optional<String> key = clip.flatMap(VoiceClip::completedStorageKey);
        if (clip.isEmpty() || key.isEmpty()) {
            settle(job, TranscriptionJobStatus.SKIPPED, CLIP_UNAVAILABLE, null, 0);
            return;
        }
        Optional<ScannedArchive> archive = read(job, clip.get(), key.get());
        if (archive.isEmpty()) {
            return;
        }
        ScannedArchive scanned = archive.get();
        VoiceClipManifest manifest = scanned.scan().manifest();
        if (job.trackIndex() < 0 || job.trackIndex() >= manifest.getTracksCount()) {
            settle(job, TranscriptionJobStatus.SKIPPED, TRACK_MISSING, connection, 0);
            return;
        }
        VoiceTrack track = manifest.getTracks(job.trackIndex());
        List<TimeSpan> spans = spansFor(job, manifest, track);
        if (spans.isEmpty()) {
            settle(job, TranscriptionJobStatus.SKIPPED, NO_SPEECH, connection, 0);
            return;
        }
        List<SpeechRequest> requests;
        try {
            requests = requests(connection.provider(), scanned, manifest, job.trackIndex(), spans);
        } catch (AudioFormatException e) {
            settle(job, TranscriptionJobStatus.SKIPPED, AUDIO_INVALID, connection, 0);
            return;
        }
        long submittedMs = requests.stream().mapToLong(SpeechRequest::durationMs).sum();
        if (requests.isEmpty()) {
            settle(job, TranscriptionJobStatus.SKIPPED, NO_SPEECH, connection, 0);
            return;
        }
        long clipLimitMs = settings.settings().effectiveLimits().maxMinutesPerClip() * 60_000L;
        long alreadySubmitted = unitOfWork.read(() -> jobs.submittedForClip(job.clipId()));
        if (alreadySubmitted + submittedMs > clipLimitMs) {
            settle(job, TranscriptionJobStatus.SKIPPED, CLIP_LIMIT, connection, 0);
            return;
        }
        List<String> hints = hintSource.hints(manifest.getTracksList().stream().map(VoiceTrack::getSpeakerName).toList(),
            manifest.getServerName());
        UsageGuard.Admission admission = usage.admit(job.lane(), connection.provider(),
            requests.stream().map(SpeechRequest::durationMs).toList());
        Optional<UsageGuard.Admitted> granted = admission.granted();
        if (granted.isEmpty()) {
            refused(job, admission);
            return;
        }
        try (UsageGuard.Admitted admitted = granted.get()) {
            transcribe(job, connection, manifest, track, spans, requests, hints, submittedMs, admitted);
        }
    }

    private void transcribe(TranscriptionJob job, TranscriptionConnection connection, VoiceClipManifest manifest, VoiceTrack track,
                            List<TimeSpan> spans, List<SpeechRequest> requests, List<String> hints, long submittedMs,
                            UsageGuard.Admitted admitted) {
        TranscriptionProviderDefinition provider = connection.provider();
        List<Segment> segments = new ArrayList<>();
        String language = null;
        long sentMs = 0;
        try {
            for (int part = 0; part < requests.size(); part++) {
                SpeechRequest request = requests.get(part);
                if (!renewed(job)) {
                    return;
                }
                TranscriptionAudio audio = preparer.prepare(provider, request.oggOpus(), request.durationMs(),
                    "voice-" + job.trackIndex() + "-" + part);
                TranscriptSegments result = clients.forProtocol(provider.protocol())
                    .transcribe(connection, new TranscriptionRequest(audio, hints), AiDeadline.after(TranscriptionTimeouts.RESPONSE));
                admitted.spent(TranscriptionUsage.requestCharge(provider, request.durationMs()));
                sentMs += request.durationMs();
                segments.addAll(onClipTimeline(result, request.offsets()));
                language = language == null ? result.language() : language;
            }
        } catch (AiCallFailedException e) {
            failed(job, admitted, e.failure().kind(), sentMs);
            return;
        } catch (AudioDecodeException e) {
            decodeFailed(job, admitted, e.kind(), connection, sentMs);
            return;
        }
        List<TranscriptLine> lines = SegmentFilter.filter(segments, new SegmentFilter.Context(spans, SpeechSpans.totalMs(spans),
            HintTokens.of(hints), connection.languages(), language, provider.capabilities()));
        boolean target = track.getRole() == VoiceTrackRole.VOICE_TRACK_ROLE_TARGET;
        VoiceTranscript transcript = new VoiceTranscript(job.clipId(), job.trackIndex(), provider.id(), modelOf(connection),
            language == null || language.isBlank() ? null : SegmentFilter.primary(language),
            provider.capabilities().segmentTimestamps(), provider.capabilities().speechProbability(),
            provider.capabilities().modelTranscriber(), target || job.fullTrack(), lines, clock.instant());
        boolean recorded = record(job, transcript, connection, submittedMs, target ? contextJobs(job, manifest, lines) : List.of());
        if (recorded) {
            admitted.succeeded();
            pause.resumed();
        }
    }

    private boolean record(TranscriptionJob job, VoiceTranscript transcript, TranscriptionConnection connection, long submittedMs,
                           List<TranscriptionJob> followUps) {
        return unitOfWork.write(() -> {
            Instant now = clock.instant();
            boolean finished = jobs.finish(job.id(), job.attempts(), new TranscriptionJobRepository.Settlement(TranscriptionJobStatus.DONE,
                connection.provider().id(), connection.model(), null, submittedMs), now);
            if (!finished) {
                return false;
            }
            transcripts.save(transcript);
            followUps.forEach(jobs::enqueue);
            boolean producedLines = !transcript.lines().isEmpty();
            unitOfWork.afterCommit(() -> events.publishEvent(new ClipTranscribed(job.clipId(), job.trackIndex(), producedLines)));
            return true;
        });
    }

    private static String modelOf(TranscriptionConnection connection) {
        String model = connection.model();
        return model == null ? "" : model;
    }

    private List<TranscriptionJob> contextJobs(TranscriptionJob job, VoiceClipManifest manifest, List<TranscriptLine> lines) {
        if (job.fullTrack() || lines.isEmpty()) {
            return List.of();
        }
        Instant now = clock.instant();
        List<TranscriptionJob> followUps = new ArrayList<>();
        for (int index = 0; index < manifest.getTracksCount(); index++) {
            if (index != job.trackIndex()) {
                followUps.add(TranscriptionJobs.queued(EntityIds.next(), job.clipId(), index, job.lane(), job.requestedBy(),
                    job.requestedById(), false, now));
            }
        }
        return followUps;
    }

    private List<TimeSpan> spansFor(TranscriptionJob job, VoiceClipManifest manifest, VoiceTrack track) {
        if (job.fullTrack() || track.getRole() == VoiceTrackRole.VOICE_TRACK_ROLE_TARGET) {
            return TrackWindows.speech(track);
        }
        List<TranscriptLine> targetLines = unitOfWork.read(() -> transcripts.findByClip(job.clipId())).stream()
            .filter(transcript -> transcript.trackIndex() < manifest.getTracksCount()
                && manifest.getTracks(transcript.trackIndex()).getRole() == VoiceTrackRole.VOICE_TRACK_ROLE_TARGET)
            .flatMap(transcript -> transcript.lines().stream())
            .toList();
        return TrackWindows.nearTargetSpeech(track, targetLines, Integer.toUnsignedLong(manifest.getDurationMs()));
    }

    private static List<SpeechRequest> requests(TranscriptionProviderDefinition provider, ScannedArchive scanned,
                                                VoiceClipManifest manifest, int trackIndex, List<TimeSpan> spans)
        throws AudioFormatException {
        long maxRequestMs = provider.input() == TranscriptionInput.WAV_ONLY
            ? TranscriptionAudioPreparer.wavSeconds(provider) * 1000L
            : provider.limits().maxRequestSeconds() * 1000L;
        if (maxRequestMs <= 0) {
            throw new AudioFormatException("the provider accepts no audio");
        }
        ArchiveEntry entry = scanned.scan().track(trackIndex);
        return SpeechOnlyRequestBuilder.build(scanned.data(), entry.dataOffset(), entry.size(),
            VoiceClipFormat.maxPacketBytes(manifest.getVoicePlugin().getKind()), spans, maxRequestMs, provider.limits().maxRequestBytes());
    }

    private static List<Segment> onClipTimeline(TranscriptSegments result, OffsetTable offsets) {
        List<Segment> mapped = new ArrayList<>(result.segments().size());
        for (Segment segment : result.segments()) {
            long start = offsets.toClipMs(segment.startMs());
            long end = Math.max(start, offsets.toClipMs(segment.endMs()));
            mapped.add(new Segment(start, end, segment.text(), segment.scores()));
        }
        return mapped;
    }

    private Optional<ScannedArchive> read(TranscriptionJob job, VoiceClip clip, String key) {
        try (InputStream file = storage.read(key)) {
            Optional<byte[]> data = VoiceArchives.readBounded(file, clip.fileSize());
            if (data.isEmpty()) {
                settle(job, TranscriptionJobStatus.SKIPPED, AUDIO_INVALID, null, 0);
                return Optional.empty();
            }
            return Optional.of(new ScannedArchive(data.get(), VoiceArchives.scan(data.get())));
        } catch (VoiceFormatException e) {
            settle(job, TranscriptionJobStatus.SKIPPED, AUDIO_INVALID, null, 0);
            return Optional.empty();
        } catch (IOException | RuntimeException e) {
            log.warn("Voice clip {} could not be read for transcription: {}", job.clipId(), e.getClass().getSimpleName());
            retry(job, true, STORAGE_UNAVAILABLE, RETRY_BACKOFF);
            return Optional.empty();
        }
    }

    private void refused(TranscriptionJob job, UsageGuard.Admission admission) {
        UsageRefusal budget = admission.budget();
        if (budget != null) {
            pause.paused(TranscriptionPauseNotice.BUDGET);
            Instant now = clock.instant();
            Instant resets = budget.resetsAt();
            AiFailureKind kind = UsageGuard.budgetFailure(budget);
            retry(job, false, kind.name(), resets.isAfter(now) ? Duration.between(now, resets) : PAUSED_BACKOFF);
            return;
        }
        if (admission.paused()) {
            pause.paused(TranscriptionPauseNotice.PROVIDER_FAILING);
        }
        AiFailureKind refusal = admission.refusal();
        retry(job, false, refusal == null ? AiFailureKind.BUSY.name() : refusal.name(), admission.paused() ? PAUSED_BACKOFF : RETRY_BACKOFF);
    }

    private void failed(TranscriptionJob job, UsageGuard.Admitted admitted, AiFailureKind kind, long sentMs) {
        boolean paused = admitted.failed(kind);
        log.info("Transcription of voice clip {} track {} failed: kind {}", job.clipId(), job.trackIndex(), kind);
        if (CONFIGURATION.contains(kind)) {
            pause.paused(TranscriptionPauseNotice.CONFIGURATION);
            retry(job, false, kind.name(), PAUSED_BACKOFF, sentMs);
            return;
        }
        if (paused) {
            pause.paused(TranscriptionPauseNotice.PROVIDER_FAILING);
        }
        if (RETRIED.contains(kind)) {
            retry(job, true, kind.name(), paused ? PAUSED_BACKOFF : RETRY_BACKOFF.multipliedBy(Math.max(1, job.attempts())), sentMs);
            return;
        }
        settle(job, TranscriptionJobStatus.FAILED, kind.name(), null, sentMs);
    }

    private void decodeFailed(TranscriptionJob job, UsageGuard.Admitted admitted, AiFailureKind kind, TranscriptionConnection connection,
                              long sentMs) {
        admitted.released();
        log.info("Audio of voice clip {} track {} could not be prepared for transcription: kind {}", job.clipId(), job.trackIndex(), kind);
        switch (kind) {
            case BUSY -> retry(job, false, DECODER_BUSY, RETRY_BACKOFF, sentMs);
            case TIMEOUT -> retry(job, true, DECODE_TIMEOUT, RETRY_BACKOFF, sentMs);
            default -> settle(job, TranscriptionJobStatus.FAILED, AUDIO_INVALID, connection, sentMs);
        }
    }

    private boolean renewed(TranscriptionJob job) {
        Instant now = clock.instant();
        return unitOfWork.write(() -> jobs.renew(job.id(), job.attempts(), now.plus(LEASE), now));
    }

    private void retry(TranscriptionJob job, boolean countAttempt, String errorCode, Duration delay) {
        retry(job, countAttempt, errorCode, delay, 0);
    }

    private void retry(TranscriptionJob job, boolean countAttempt, String errorCode, Duration delay, long sentMs) {
        if (countAttempt && job.lastAttempt()) {
            settle(job, TranscriptionJobStatus.FAILED, errorCode, null, sentMs);
            return;
        }
        Instant now = clock.instant();
        unitOfWork.write(() -> jobs.retryLater(job.id(), job.attempts(), countAttempt, errorCode, sentMs, now.plus(delay), now));
    }

    void exhausted(TranscriptionJob job) {
        settle(job, new TranscriptionJobRepository.Settlement(TranscriptionJobStatus.FAILED, job.provider(), job.model(),
            ATTEMPTS_EXHAUSTED, 0));
    }

    private void settle(TranscriptionJob job, TranscriptionJobStatus status, String errorCode, @Nullable TranscriptionConnection connection,
                        long submittedMs) {
        settle(job, new TranscriptionJobRepository.Settlement(status, connection == null ? null : connection.provider().id(),
            connection == null ? null : connection.model(), errorCode, submittedMs));
    }

    private void settle(TranscriptionJob job, TranscriptionJobRepository.Settlement settlement) {
        Instant now = clock.instant();
        boolean settled = unitOfWork.write(() -> {
            boolean finished = jobs.finish(job.id(), job.attempts(), settlement, now);
            if (finished) {
                unitOfWork.afterCommit(() -> events.publishEvent(new ClipTranscribed(job.clipId(), job.trackIndex(), false)));
            }
            return finished;
        });
        if (!settled) {
            log.debug("Transcription job {} was no longer held when it settled", job.id());
        }
    }

    private static final class ScannedArchive {
        private final byte[] data;
        private final ScannedVoiceClip scan;

        private ScannedArchive(byte[] data, ScannedVoiceClip scan) {
            this.data = data;
            this.scan = scan;
        }

        private byte[] data() {
            return data;
        }

        private ScannedVoiceClip scan() {
            return scan;
        }
    }
}
