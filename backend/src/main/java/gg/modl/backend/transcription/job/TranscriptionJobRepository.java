package gg.modl.backend.transcription.job;

import gg.modl.backend.transcription.usage.TranscriptionLane;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface TranscriptionJobRepository {
    boolean enqueue(TranscriptionJob job);

    Optional<TranscriptionJob> findById(String jobId);

    List<TranscriptionJob> findByClip(String clipId);

    Map<String, List<TranscriptionJob>> findByClips(Collection<String> clipIds);

    List<TranscriptionJob> findClaimable(TranscriptionLane lane, Instant now, int limit);

    boolean claim(TranscriptionJob job, Instant leaseExpiresAt, Instant now);

    boolean adopt(String jobId, String staffId, boolean fullTrack, Instant now);

    boolean renew(String jobId, int attempts, long reservedMs, Instant leaseExpiresAt, Instant now);

    boolean finish(String jobId, int attempts, Settlement settlement, Instant now);

    boolean retryLater(String jobId, int attempts, boolean countAttempt, String errorCode, long newlySubmittedMs, Instant notBefore,
                       Instant now);

    boolean requeue(String jobId, TranscriptionRequester requestedBy, @Nullable String requestedById, boolean fullTrack, Instant now);

    long countUnsettled(TranscriptionLane lane);

    int countClipsRequestedAutomatically(String reporterId, Instant since);

    List<Instant> staffClipRequests(String staffId, Instant since, int limit);

    long submittedForClip(String clipId);

    long reservedForClip(String clipId);

    long countSettledSince(TranscriptionJobStatus status, Instant since);

    int deleteTracks(String clipId, Collection<Integer> trackIndexes);

    void moveTrack(String clipId, int fromIndex, int toIndex);

    record Settlement(TranscriptionJobStatus status, @Nullable String provider, @Nullable String model, @Nullable String errorCode,
                      long newlySubmittedMs) {
    }
}
