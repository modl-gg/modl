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
            Map<String, List<TranscriptionJob>> existing = jobs.findByClips(clipIds);
            Set<String> transcribed = transcripts.findByClips(clipIds).keySet();
            int allowance = reporterId == null ? Integer.MAX_VALUE
                : limits.autoPerReporterPerHour() - jobs.countClipsRequestedSince(requestedBy, reporterId, now.minus(REQUEST_WINDOW));
            int enqueued = 0;
            for (VoiceClip clip : clips.findByIds(clipIds)) {
                if (enqueued >= allowance) {
                    break;
                }
                if (!clip.isComplete() || existing.containsKey(clip.id()) || transcribed.contains(clip.id())) {
                    continue;
                }
                Optional<VoiceClipSpeaker> target = targetOf(clips.speakers(clip.id()));
                if (target.isPresent() && jobs.enqueue(queued(EntityIds.next(), clip.id(), target.get().trackIndex(), TranscriptionLane.REPORT,
                    requestedBy, reporterId, false, now))) {
                    enqueued++;
                }
            }
            return enqueued;
        });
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
            Set<Integer> transcribed = transcripts.findByClip(clip.id()).stream().map(VoiceTranscript::trackIndex)
                .collect(Collectors.toSet());
            boolean fullTrack = allTracks || targetOf(speakers).isEmpty();
            for (VoiceClipSpeaker speaker : wanted) {
                TranscriptionJob current = existing.get(speaker.trackIndex());
                if (transcribed.contains(speaker.trackIndex())) {
                    continue;
                }
                if (current == null) {
                    jobs.enqueue(queued(EntityIds.next(), clip.id(), speaker.trackIndex(), TranscriptionLane.REPORT,
                        TranscriptionRequester.STAFF, staffId, fullTrack, now));
                } else if (current.status() == TranscriptionJobStatus.FAILED || current.status() == TranscriptionJobStatus.SKIPPED) {
                    jobs.requeue(current.id(), TranscriptionRequester.STAFF, staffId, fullTrack, now);
                }
            }
            return null;
        });
    }

    public Coverage coverage() {
        Instant since = clock.instant().minus(TranscriptionJobRetentionTask.DONE_KEPT);
        return unitOfWork.read(() -> new Coverage(jobs.countSettledSince(TranscriptionJobStatus.DONE, since),
            jobs.countSettledSince(TranscriptionJobStatus.FAILED, since), jobs.countSettledSince(TranscriptionJobStatus.SKIPPED, since)));
    }

    public record Coverage(long done, long failed, long skipped) {
    }

    public long queued() {
        return unitOfWork.read(() -> jobs.countUnsettled(TranscriptionLane.REPORT) + jobs.countUnsettled(TranscriptionLane.LIVE));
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
