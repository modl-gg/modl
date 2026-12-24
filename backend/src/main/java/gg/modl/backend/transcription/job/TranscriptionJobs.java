package gg.modl.backend.transcription.job;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.transcription.TranscriptionFailures;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.settings.TranscriptionUsageLimits;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.transcription.transcript.VoiceTranscriptRepository;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TranscriptionJobs {
    static final Duration REQUEST_WINDOW = Duration.ofHours(1);
    static final Duration COVERAGE_WINDOW = Duration.ofDays(7);

    private final TranscriptionJobRepository jobs;
    private final VoiceClipRepository clips;
    private final VoiceTranscriptRepository transcripts;
    private final TranscriptionSettingsService settings;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public static TranscriptionJob queued(String id, String clipId, int trackIndex, TranscriptionLane lane,
                                          TranscriptionRequester requestedBy, @Nullable String requestedById, boolean fullTrack,
                                          Instant now) {
        return TranscriptionJob.builder()
            .id(id)
            .clipId(clipId)
            .trackIndex(trackIndex)
            .lane(lane)
            .status(TranscriptionJobStatus.QUEUED)
            .attempts(0)
            .requestedBy(requestedBy)
            .requestedById(requestedById)
            .fullTrack(fullTrack)
            .submittedMs(0)
            .createdAt(now)
            .updatedAt(now)
            .build();
    }

    public int requestAutomatic(Collection<String> clipIds, TranscriptionRequester requestedBy, @Nullable String reporterId) {
        if (!requestedBy.automatic() || clipIds.isEmpty() || settings.usable().isEmpty()) {
            return 0;
        }
        TranscriptionUsageLimits limits = settings.settings().effectiveLimits();
        return unitOfWork.write(() -> {
            Instant now = clock.instant();
            List<AwaitingClip> awaiting = awaitingAmong(clipIds);
            if (awaiting.isEmpty()) {
                return 0;
            }
            int allowance = reporterId == null ? Integer.MAX_VALUE
                : limits.autoPerReporterPerHour() - jobs.countClipsRequestedSince(requestedBy, reporterId, now.minus(REQUEST_WINDOW));
            Map<String, List<VoiceClipSpeaker>> speakers = clips.speakersOf(awaiting.stream().map(AwaitingClip::clipId).toList());
            int enqueued = 0;
            for (AwaitingClip clip : awaiting) {
                if (enqueued >= allowance) {
                    break;
                }
                if (queueAutomatic(clip, speakers.getOrDefault(clip.clipId(), List.of()), requestedBy, reporterId, now)) {
                    enqueued++;
                }
            }
            return enqueued;
        });
    }

    private boolean queueAutomatic(AwaitingClip clip, List<VoiceClipSpeaker> speakers, TranscriptionRequester requestedBy,
                                   @Nullable String reporterId, Instant now) {
        if (!clip.skippedWhileOff().isEmpty()) {
            boolean requeued = false;
            for (TranscriptionJob job : clip.skippedWhileOff()) {
                requeued |= jobs.requeue(job.id(), requestedBy, reporterId, job.fullTrack(), now);
            }
            return requeued;
        }
        Optional<VoiceClipSpeaker> target = targetOf(speakers);
        return target.isPresent() && jobs.enqueue(queued(EntityIds.next(), clip.clipId(), target.get().trackIndex(),
            TranscriptionLane.REPORT, requestedBy, reporterId, false, now));
    }

    public List<String> awaitingTranscription(Collection<String> clipIds) {
        if (clipIds.isEmpty() || settings.usable().isEmpty()) {
            return List.of();
        }
        return unitOfWork.read(() -> awaitingAmong(clipIds).stream().map(AwaitingClip::clipId).toList());
    }

    private List<AwaitingClip> awaitingAmong(Collection<String> clipIds) {
        Map<String, List<TranscriptionJob>> existing = jobs.findByClips(clipIds);
        Set<String> transcribed = transcripts.findByClips(clipIds).keySet();
        List<AwaitingClip> awaiting = new ArrayList<>();
        for (VoiceClip clip : clips.findByIds(clipIds)) {
            List<TranscriptionJob> known = existing.getOrDefault(clip.id(), List.of());
            List<TranscriptionJob> skippedWhileOff = known.stream().filter(TranscriptionJob::skippedWhileOff).toList();
            boolean neverRequested = known.isEmpty() && !transcribed.contains(clip.id());
            if (clip.isComplete() && (neverRequested || !skippedWhileOff.isEmpty())) {
                awaiting.add(new AwaitingClip(clip.id(), skippedWhileOff));
            }
        }
        return awaiting;
    }

    private record AwaitingClip(String clipId, List<TranscriptionJob> skippedWhileOff) {
    }

    public void requestManual(String clipId, String staffId, boolean allTracks) {
        if (settings.usable().isEmpty()) {
            throw TranscriptionFailures.notConfigured();
        }
        TranscriptionUsageLimits limits = settings.settings().effectiveLimits();
        unitOfWork.write(() -> {
            Instant now = clock.instant();
            VoiceClip clip = clips.findById(clipId).filter(VoiceClip::isComplete).orElseThrow(TranscriptionFailures::clipNotReady);
            if (jobs.countClipsRequestedSince(TranscriptionRequester.STAFF, staffId, now.minus(REQUEST_WINDOW))
                >= limits.manualPerStaffPerHour()) {
                throw TranscriptionFailures.staffLimit(REQUEST_WINDOW);
            }
            List<VoiceClipSpeaker> speakers = clips.speakers(clip.id());
            List<VoiceClipSpeaker> wanted = allTracks ? speakers : targetOf(speakers).map(List::of).orElse(speakers);
            Map<Integer, TranscriptionJob> existing = jobsByTrack(jobs.findByClip(clip.id()));
            Map<Integer, Boolean> transcribedInFull = transcripts.findByClip(clip.id()).stream()
                .collect(Collectors.toMap(VoiceTranscript::trackIndex, VoiceTranscript::fullTrack));
            boolean fullTrack = allTracks || targetOf(speakers).isEmpty();
            for (VoiceClipSpeaker speaker : wanted) {
                if (!wantsTranscript(transcribedInFull.get(speaker.trackIndex()), fullTrack)) {
                    continue;
                }
                TranscriptionJob current = existing.get(speaker.trackIndex());
                if (current == null) {
                    jobs.enqueue(queued(EntityIds.next(), clip.id(), speaker.trackIndex(), TranscriptionLane.REPORT,
                        TranscriptionRequester.STAFF, staffId, fullTrack, now));
                } else if (current.status().settled()) {
                    jobs.requeue(current.id(), TranscriptionRequester.STAFF, staffId, fullTrack, now);
                } else if (current.requestedBy().automatic() || (fullTrack && !current.fullTrack())) {
                    jobs.adopt(current.id(), staffId, fullTrack, now);
                }
            }
            return null;
        });
    }

    public Coverage coverage() {
        Instant since = clock.instant().minus(COVERAGE_WINDOW);
        return unitOfWork.read(() -> new Coverage(jobs.countSettledSince(TranscriptionJobStatus.DONE, since),
            jobs.countSettledSince(TranscriptionJobStatus.FAILED, since), jobs.countSettledSince(TranscriptionJobStatus.SKIPPED, since)));
    }

    public record Coverage(long done, long failed, long skipped) {
    }

    public long queued() {
        return unitOfWork.read(() -> jobs.countUnsettled(TranscriptionLane.REPORT) + jobs.countUnsettled(TranscriptionLane.LIVE));
    }

    static boolean wantsTranscript(@Nullable Boolean transcribedInFull, boolean fullTrack) {
        return transcribedInFull == null || (fullTrack && !transcribedInFull);
    }

    private static Map<Integer, TranscriptionJob> jobsByTrack(List<TranscriptionJob> found) {
        Map<Integer, TranscriptionJob> byTrack = new HashMap<>();
        found.forEach(job -> byTrack.put(job.trackIndex(), job));
        return byTrack;
    }

    static Optional<VoiceClipSpeaker> targetOf(List<VoiceClipSpeaker> speakers) {
        return speakers.stream().filter(speaker -> speaker.role() == VoiceSpeakerRole.TARGET).findFirst();
    }
}
