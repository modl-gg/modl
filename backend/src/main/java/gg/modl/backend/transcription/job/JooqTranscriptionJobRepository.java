package gg.modl.backend.transcription.job;

import static gg.modl.backend.database.jooq.Tables.TRANSCRIPTION_JOBS;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.InsertIfAbsent;
import gg.modl.backend.database.jooq.Indexes;
import gg.modl.backend.database.jooq.tables.records.TranscriptionJobsRecord;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.UpdateSetMoreStep;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqTranscriptionJobRepository implements TranscriptionJobRepository {
    private static final List<String> UNSETTLED = TranscriptionJobStatus.UNSETTLED.stream().map(Enum::name).sorted().toList();
    private static final List<String> REQUEUEABLE = List.of(TranscriptionJobStatus.DONE.name(), TranscriptionJobStatus.FAILED.name(),
        TranscriptionJobStatus.SKIPPED.name());

    private final DSLContext dsl;
    private final InsertIfAbsent insertIfAbsent;

    @Override
    public boolean enqueue(TranscriptionJob job) {
        TranscriptionJobsRecord row = new TranscriptionJobsRecord();
        row.setId(TextLimits.require(TRANSCRIPTION_JOBS.ID, job.id()));
        row.setClipId(TextLimits.require(TRANSCRIPTION_JOBS.CLIP_ID, job.clipId()));
        row.setTrackIndex(job.trackIndex());
        row.setLane(TextLimits.require(TRANSCRIPTION_JOBS.LANE, job.lane().name()));
        row.setStatus(TextLimits.require(TRANSCRIPTION_JOBS.STATUS, job.status().name()));
        row.setAttempts(job.attempts());
        row.setLeaseExpiresAt(job.leaseExpiresAt());
        row.setRequestedBy(TextLimits.require(TRANSCRIPTION_JOBS.REQUESTED_BY, job.requestedBy().name()));
        row.setRequestedById(TextLimits.requireIfPresent(TRANSCRIPTION_JOBS.REQUESTED_BY_ID, job.requestedById()));
        row.setFullTrack(job.fullTrack());
        row.setSubmittedMs(job.submittedMs());
        row.setRequestedAt(job.requestedAt());
        row.setCreatedAt(job.createdAt());
        row.setUpdatedAt(job.updatedAt());
        return insertIfAbsent.on(TRANSCRIPTION_JOBS, Indexes.UQ_TRANSCRIPTION_JOBS_TRACK).insert(row);
    }

    @Override
    public Optional<TranscriptionJob> findById(String jobId) {
        if (!TextLimits.canMatch(TRANSCRIPTION_JOBS.ID, jobId)) {
            return Optional.empty();
        }
        return dsl.selectFrom(TRANSCRIPTION_JOBS).where(TRANSCRIPTION_JOBS.ID.eq(jobId)).fetchOptional()
            .map(JooqTranscriptionJobRepository::toJob);
    }

    @Override
    public List<TranscriptionJob> findByClip(String clipId) {
        if (!TextLimits.canMatch(TRANSCRIPTION_JOBS.CLIP_ID, clipId)) {
            return List.of();
        }
        return dsl.selectFrom(TRANSCRIPTION_JOBS)
            .where(TRANSCRIPTION_JOBS.CLIP_ID.eq(clipId))
            .orderBy(TRANSCRIPTION_JOBS.TRACK_INDEX)
            .fetch(JooqTranscriptionJobRepository::toJob);
    }

    @Override
    public Map<String, List<TranscriptionJob>> findByClips(Collection<String> clipIds) {
        List<String> matchable = clipIds.stream().distinct().filter(id -> TextLimits.canMatch(TRANSCRIPTION_JOBS.CLIP_ID, id)).toList();
        List<TranscriptionJob> found = InClauseChunks.collect(matchable, chunk -> dsl.selectFrom(TRANSCRIPTION_JOBS)
            .where(TRANSCRIPTION_JOBS.CLIP_ID.in(chunk))
            .orderBy(TRANSCRIPTION_JOBS.CLIP_ID, TRANSCRIPTION_JOBS.TRACK_INDEX)
            .fetch(JooqTranscriptionJobRepository::toJob));
        Map<String, List<TranscriptionJob>> byClip = new LinkedHashMap<>();
        found.forEach(job -> byClip.computeIfAbsent(job.clipId(), ignored -> new ArrayList<>()).add(job));
        return byClip;
    }

    @Override
    public List<TranscriptionJob> findClaimable(TranscriptionLane lane, Instant now, int limit) {
        return dsl.selectFrom(TRANSCRIPTION_JOBS)
            .where(TRANSCRIPTION_JOBS.LANE.eq(lane.name()))
            .and(claimable(now))
            .orderBy(TRANSCRIPTION_JOBS.CREATED_AT, TRANSCRIPTION_JOBS.ID)
            .limit(Math.max(1, limit))
            .fetch(JooqTranscriptionJobRepository::toJob);
    }

    @Override
    public boolean claim(TranscriptionJob job, Instant leaseExpiresAt, Instant now) {
        return dsl.update(TRANSCRIPTION_JOBS)
            .set(TRANSCRIPTION_JOBS.STATUS, TranscriptionJobStatus.RUNNING.name())
            .set(TRANSCRIPTION_JOBS.ATTEMPTS, job.attempts() + 1)
            .set(TRANSCRIPTION_JOBS.RESERVED_MS, 0L)
            .set(TRANSCRIPTION_JOBS.LEASE_EXPIRES_AT, leaseExpiresAt)
            .set(TRANSCRIPTION_JOBS.UPDATED_AT, now)
            .where(TRANSCRIPTION_JOBS.ID.eq(job.id()))
            .and(TRANSCRIPTION_JOBS.ATTEMPTS.eq(job.attempts()))
            .and(TRANSCRIPTION_JOBS.ATTEMPTS.lt(TranscriptionJob.MAX_ATTEMPTS))
            .and(TRANSCRIPTION_JOBS.TRACK_INDEX.eq(job.trackIndex()))
            .and(TRANSCRIPTION_JOBS.FULL_TRACK.eq(job.fullTrack()))
            .and(TRANSCRIPTION_JOBS.REQUESTED_BY.eq(job.requestedBy().name()))
            .and(claimable(now))
            .execute() == 1;
    }

    @Override
    public boolean adopt(String jobId, String staffId, boolean fullTrack, Instant now) {
        UpdateSetMoreStep<TranscriptionJobsRecord> adopted = dsl.update(TRANSCRIPTION_JOBS)
            .set(TRANSCRIPTION_JOBS.REQUESTED_BY, TranscriptionRequester.STAFF.name())
            .set(TRANSCRIPTION_JOBS.REQUESTED_BY_ID, TextLimits.require(TRANSCRIPTION_JOBS.REQUESTED_BY_ID, staffId))
            .set(TRANSCRIPTION_JOBS.REQUESTED_AT, now)
            .set(TRANSCRIPTION_JOBS.UPDATED_AT, now);
        if (fullTrack) {
            adopted = adopted.set(TRANSCRIPTION_JOBS.FULL_TRACK, true);
        }
        return adopted.where(TRANSCRIPTION_JOBS.ID.eq(jobId))
            .and(TRANSCRIPTION_JOBS.STATUS.in(UNSETTLED))
            .execute() == 1;
    }

    @Override
    public boolean renew(String jobId, int attempts, long reservedMs, Instant leaseExpiresAt, Instant now) {
        return dsl.update(TRANSCRIPTION_JOBS)
            .set(TRANSCRIPTION_JOBS.RESERVED_MS, Math.max(0, reservedMs))
            .set(TRANSCRIPTION_JOBS.LEASE_EXPIRES_AT, leaseExpiresAt)
            .set(TRANSCRIPTION_JOBS.UPDATED_AT, now)
            .where(heldBy(jobId, attempts))
            .execute() == 1;
    }

    @Override
    public boolean finish(String jobId, int attempts, Settlement settlement, Instant now) {
        if (!settlement.status().settled()) {
            throw new IllegalArgumentException("A job finishes only in a settled status");
        }
        return dsl.update(TRANSCRIPTION_JOBS)
            .set(TRANSCRIPTION_JOBS.STATUS, settlement.status().name())
            .set(TRANSCRIPTION_JOBS.LEASE_EXPIRES_AT, (Instant) null)
            .set(TRANSCRIPTION_JOBS.PROVIDER, TextLimits.requireIfPresent(TRANSCRIPTION_JOBS.PROVIDER, settlement.provider()))
            .set(TRANSCRIPTION_JOBS.MODEL, TextLimits.requireIfPresent(TRANSCRIPTION_JOBS.MODEL, settlement.model()))
            .set(TRANSCRIPTION_JOBS.ERROR_CODE, TextLimits.requireIfPresent(TRANSCRIPTION_JOBS.ERROR_CODE, settlement.errorCode()))
            .set(TRANSCRIPTION_JOBS.SUBMITTED_MS, TRANSCRIPTION_JOBS.SUBMITTED_MS.plus(Math.max(0, settlement.newlySubmittedMs())))
            .set(TRANSCRIPTION_JOBS.RESERVED_MS, 0L)
            .set(TRANSCRIPTION_JOBS.UPDATED_AT, now)
            .where(heldBy(jobId, attempts))
            .execute() == 1;
    }

    @Override
    public boolean retryLater(String jobId, int attempts, boolean countAttempt, String errorCode, long newlySubmittedMs, Instant notBefore,
                              Instant now) {
        return dsl.update(TRANSCRIPTION_JOBS)
            .set(TRANSCRIPTION_JOBS.STATUS, TranscriptionJobStatus.QUEUED.name())
            .set(TRANSCRIPTION_JOBS.ATTEMPTS, countAttempt ? attempts : Math.max(0, attempts - 1))
            .set(TRANSCRIPTION_JOBS.LEASE_EXPIRES_AT, notBefore)
            .set(TRANSCRIPTION_JOBS.ERROR_CODE, TextLimits.require(TRANSCRIPTION_JOBS.ERROR_CODE, errorCode))
            .set(TRANSCRIPTION_JOBS.SUBMITTED_MS, TRANSCRIPTION_JOBS.SUBMITTED_MS.plus(Math.max(0, newlySubmittedMs)))
            .set(TRANSCRIPTION_JOBS.RESERVED_MS, 0L)
            .set(TRANSCRIPTION_JOBS.UPDATED_AT, now)
            .where(heldBy(jobId, attempts))
            .execute() == 1;
    }

    @Override
    public boolean requeue(String jobId, TranscriptionRequester requestedBy, @Nullable String requestedById, boolean fullTrack,
                           Instant now) {
        return dsl.update(TRANSCRIPTION_JOBS)
            .set(TRANSCRIPTION_JOBS.STATUS, TranscriptionJobStatus.QUEUED.name())
            .set(TRANSCRIPTION_JOBS.ATTEMPTS, 0)
            .set(TRANSCRIPTION_JOBS.LEASE_EXPIRES_AT, (Instant) null)
            .set(TRANSCRIPTION_JOBS.ERROR_CODE, (String) null)
            .set(TRANSCRIPTION_JOBS.REQUESTED_BY, requestedBy.name())
            .set(TRANSCRIPTION_JOBS.REQUESTED_BY_ID, TextLimits.requireIfPresent(TRANSCRIPTION_JOBS.REQUESTED_BY_ID, requestedById))
            .set(TRANSCRIPTION_JOBS.FULL_TRACK, fullTrack)
            .set(TRANSCRIPTION_JOBS.REQUESTED_AT, now)
            .set(TRANSCRIPTION_JOBS.CREATED_AT, now)
            .set(TRANSCRIPTION_JOBS.UPDATED_AT, now)
            .where(TRANSCRIPTION_JOBS.ID.eq(jobId))
            .and(TRANSCRIPTION_JOBS.STATUS.in(REQUEUEABLE))
            .execute() == 1;
    }

    @Override
    public long countSettledSince(TranscriptionJobStatus status, Instant since) {
        Long count = dsl.selectCount()
            .from(TRANSCRIPTION_JOBS)
            .where(TRANSCRIPTION_JOBS.STATUS.eq(status.name()))
            .and(TRANSCRIPTION_JOBS.UPDATED_AT.ge(since))
            .fetchOne(0, Long.class);
        return count == null ? 0L : count;
    }

    @Override
    public long countUnsettled(TranscriptionLane lane) {
        Long count = dsl.selectCount()
            .from(TRANSCRIPTION_JOBS)
            .where(TRANSCRIPTION_JOBS.LANE.eq(lane.name()))
            .and(TRANSCRIPTION_JOBS.STATUS.in(UNSETTLED))
            .fetchOne(0, Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public int countClipsRequestedAutomatically(String reporterId, Instant since) {
        if (!TextLimits.canMatch(TRANSCRIPTION_JOBS.REQUESTED_BY_ID, reporterId)) {
            return 0;
        }
        Integer count = dsl.select(DSL.countDistinct(TRANSCRIPTION_JOBS.CLIP_ID))
            .from(TRANSCRIPTION_JOBS)
            .where(TRANSCRIPTION_JOBS.REQUESTED_BY_ID.eq(reporterId))
            .and(TRANSCRIPTION_JOBS.REQUESTED_AT.ge(since))
            .and(TRANSCRIPTION_JOBS.REQUESTED_BY.ne(TranscriptionRequester.STAFF.name()))
            .fetchOne(0, Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public List<Instant> staffClipRequests(String staffId, Instant since, int limit) {
        if (!TextLimits.canMatch(TRANSCRIPTION_JOBS.REQUESTED_BY_ID, staffId)) {
            return List.of();
        }
        Field<Instant> newestRequest = DSL.max(TRANSCRIPTION_JOBS.REQUESTED_AT);
        return dsl.select(newestRequest)
            .from(TRANSCRIPTION_JOBS)
            .where(TRANSCRIPTION_JOBS.REQUESTED_BY_ID.eq(staffId))
            .and(TRANSCRIPTION_JOBS.REQUESTED_AT.ge(since))
            .and(TRANSCRIPTION_JOBS.REQUESTED_BY.eq(TranscriptionRequester.STAFF.name()))
            .groupBy(TRANSCRIPTION_JOBS.CLIP_ID)
            .orderBy(newestRequest.desc(), TRANSCRIPTION_JOBS.CLIP_ID)
            .limit(limit)
            .fetch(newestRequest);
    }

    @Override
    public long submittedForClip(String clipId) {
        return totalForClip(clipId, TRANSCRIPTION_JOBS.SUBMITTED_MS);
    }

    @Override
    public long reservedForClip(String clipId) {
        return totalForClip(clipId, TRANSCRIPTION_JOBS.RESERVED_MS);
    }

    private long totalForClip(String clipId, Field<Long> milliseconds) {
        if (!TextLimits.canMatch(TRANSCRIPTION_JOBS.CLIP_ID, clipId)) {
            return 0;
        }
        Long total = dsl.select(DSL.coalesce(DSL.sum(milliseconds), DSL.inline(BigDecimal.ZERO)))
            .from(TRANSCRIPTION_JOBS)
            .where(TRANSCRIPTION_JOBS.CLIP_ID.eq(clipId))
            .fetchOne(0, Long.class);
        return total == null ? 0 : total;
    }

    @Override
    public int deleteTracks(String clipId, Collection<Integer> trackIndexes) {
        if (trackIndexes.isEmpty() || !TextLimits.canMatch(TRANSCRIPTION_JOBS.CLIP_ID, clipId)) {
            return 0;
        }
        return dsl.deleteFrom(TRANSCRIPTION_JOBS)
            .where(TRANSCRIPTION_JOBS.CLIP_ID.eq(clipId))
            .and(TRANSCRIPTION_JOBS.TRACK_INDEX.in(trackIndexes))
            .execute();
    }

    @Override
    public void moveTrack(String clipId, int fromIndex, int toIndex) {
        dsl.update(TRANSCRIPTION_JOBS)
            .set(TRANSCRIPTION_JOBS.TRACK_INDEX, toIndex)
            .where(TRANSCRIPTION_JOBS.CLIP_ID.eq(clipId))
            .and(TRANSCRIPTION_JOBS.TRACK_INDEX.eq(fromIndex))
            .execute();
    }

    private static Condition claimable(Instant now) {
        Condition leaseOpen = TRANSCRIPTION_JOBS.LEASE_EXPIRES_AT.isNull().or(TRANSCRIPTION_JOBS.LEASE_EXPIRES_AT.le(now));
        return TRANSCRIPTION_JOBS.STATUS.in(UNSETTLED).and(leaseOpen);
    }

    private static Condition heldBy(String jobId, int attempts) {
        return TRANSCRIPTION_JOBS.ID.eq(jobId)
            .and(TRANSCRIPTION_JOBS.ATTEMPTS.eq(attempts))
            .and(TRANSCRIPTION_JOBS.STATUS.eq(TranscriptionJobStatus.RUNNING.name()));
    }

    private static TranscriptionJob toJob(TranscriptionJobsRecord row) {
        return TranscriptionJob.builder()
            .id(row.getId())
            .clipId(row.getClipId())
            .trackIndex(row.getTrackIndex())
            .lane(TranscriptionLane.valueOf(row.getLane()))
            .status(TranscriptionJobStatus.valueOf(row.getStatus()))
            .attempts(row.getAttempts())
            .leaseExpiresAt(row.getLeaseExpiresAt())
            .provider(row.getProvider())
            .model(row.getModel())
            .requestedBy(TranscriptionRequester.valueOf(row.getRequestedBy()))
            .requestedById(row.getRequestedById())
            .fullTrack(Boolean.TRUE.equals(row.getFullTrack()))
            .errorCode(row.getErrorCode())
            .submittedMs(row.getSubmittedMs())
            .requestedAt(row.getRequestedAt())
            .createdAt(row.getCreatedAt())
            .updatedAt(row.getUpdatedAt())
            .build();
    }
}
