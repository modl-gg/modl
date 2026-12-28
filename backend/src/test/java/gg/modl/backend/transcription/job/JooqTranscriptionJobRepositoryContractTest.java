package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.transcription.job.TranscriptionJobRepository.Settlement;
import gg.modl.backend.transcription.settings.TranscriptionCredentialRules;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class JooqTranscriptionJobRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final Duration LEASE = Duration.ofMinutes(5);
    private static final String STAFF_ID = "staff-1";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aTrackIsQueuedOnceAndOnlyOneClaimHoldsIt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            assertThat(database.unitOfWork().write(() -> jobs.enqueue(queued("job-a", "clip", 0, NOW)))).isTrue();
            assertThat(database.unitOfWork().write(() -> jobs.enqueue(queued("job-b", "clip", 0, NOW)))).isFalse();

            TranscriptionJob found = jobs.findClaimable(TranscriptionLane.REPORT, NOW, 10).getFirst();
            assertThat(found.id()).isEqualTo("job-a");
            assertThat(database.unitOfWork().write(() -> jobs.claim(found, NOW.plus(LEASE), NOW))).isTrue();
            assertThat(database.unitOfWork().write(() -> jobs.claim(found, NOW.plus(LEASE), NOW))).isFalse();
            assertThat(jobs.findClaimable(TranscriptionLane.REPORT, NOW.plusSeconds(1), 10)).isEmpty();
            assertThat(jobs.findClaimable(TranscriptionLane.LIVE, NOW, 10)).isEmpty();

            TranscriptionJob running = jobs.findById("job-a").orElseThrow();
            assertThat(running.status()).isEqualTo(TranscriptionJobStatus.RUNNING);
            assertThat(running.attempts()).isEqualTo(1);
            assertThat(jobs.countUnsettled(TranscriptionLane.REPORT)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aJobWhoseLeaseExpiredIsClaimedAgainAfterARestart(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            database.unitOfWork().write(() -> jobs.enqueue(queued("job", "clip", 0, NOW)));
            TranscriptionJob first = jobs.findById("job").orElseThrow();
            database.unitOfWork().write(() -> jobs.claim(first, NOW.plus(LEASE), NOW));

            Instant afterRestart = NOW.plus(LEASE).plusSeconds(1);
            List<TranscriptionJob> claimable = jobs.findClaimable(TranscriptionLane.REPORT, afterRestart, 10);
            assertThat(claimable).extracting(TranscriptionJob::id).containsExactly("job");
            TranscriptionJob resumed = claimable.getFirst();
            assertThat(database.unitOfWork().write(() -> jobs.claim(resumed, afterRestart.plus(LEASE), afterRestart))).isTrue();
            assertThat(database.unitOfWork().write(() -> jobs.finish("job", 1, done(2_000), afterRestart))).isFalse();
            assertThat(database.unitOfWork().write(() -> jobs.finish("job", 2, done(2_000), afterRestart))).isTrue();

            TranscriptionJob finished = jobs.findById("job").orElseThrow();
            assertThat(finished.status()).isEqualTo(TranscriptionJobStatus.DONE);
            assertThat(finished.leaseExpiresAt()).isNull();
            assertThat(finished.provider()).isEqualTo("speaches");
            assertThat(jobs.submittedForClip("clip")).isEqualTo(2_000);
            assertThat(jobs.countUnsettled(TranscriptionLane.REPORT)).isZero();
        }
    }

    @SqlContractTest
    void aJobOutOfAttemptsIsNeverClaimed(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            database.unitOfWork().write(() -> jobs.enqueue(queued("job", "clip", 0, NOW).toBuilder()
                .attempts(TranscriptionJob.MAX_ATTEMPTS).build()));
            TranscriptionJob exhausted = jobs.findById("job").orElseThrow();

            assertThat(exhausted.lastAttempt()).isTrue();
            assertThat(database.unitOfWork().write(() -> jobs.claim(exhausted, NOW.plus(LEASE), NOW))).isFalse();
        }
    }

    @SqlContractTest
    void aRetryWaitsUntilItsTimeAndAnUncountedRetryGivesTheAttemptBack(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            database.unitOfWork().write(() -> jobs.enqueue(queued("job", "clip", 0, NOW)));
            database.unitOfWork().write(() -> jobs.claim(jobs.findById("job").orElseThrow(), NOW.plus(LEASE), NOW));
            Instant later = NOW.plusSeconds(60);

            assertThat(database.unitOfWork().write(() -> jobs.retryLater("job", 1, false, "BUDGET", 300, later, NOW))).isTrue();

            TranscriptionJob waiting = jobs.findById("job").orElseThrow();
            assertThat(waiting.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
            assertThat(waiting.attempts()).isZero();
            assertThat(waiting.errorCode()).isEqualTo("BUDGET");
            assertThat(jobs.submittedForClip("clip")).isEqualTo(300);
            assertThat(jobs.findClaimable(TranscriptionLane.REPORT, NOW.plusSeconds(59), 10)).isEmpty();
            assertThat(jobs.findClaimable(TranscriptionLane.REPORT, later, 10)).hasSize(1);
        }
    }

    @SqlContractTest
    void onlySettledJobsAreRequeuedForStaff(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            database.unitOfWork().write(() -> {
                jobs.enqueue(queued("waiting", "clip", 0, NOW));
                jobs.enqueue(queued("failed", "clip", 1, NOW));
                jobs.enqueue(queued("done", "clip", 2, NOW));
            });
            settle(database, jobs, "failed", TranscriptionJobStatus.FAILED);
            settle(database, jobs, "done", TranscriptionJobStatus.DONE);
            Instant later = NOW.plusSeconds(30);

            assertThat(database.unitOfWork().write(() -> jobs.requeue("waiting", TranscriptionRequester.STAFF, STAFF_ID, true, later))).isFalse();
            assertThat(database.unitOfWork().write(() -> jobs.requeue("failed", TranscriptionRequester.STAFF, STAFF_ID, true, later))).isTrue();
            assertThat(database.unitOfWork().write(() -> jobs.requeue("done", TranscriptionRequester.STAFF, STAFF_ID, true, later))).isTrue();

            TranscriptionJob requeued = jobs.findById("failed").orElseThrow();
            assertThat(requeued.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
            assertThat(requeued.attempts()).isZero();
            assertThat(requeued.fullTrack()).isTrue();
            assertThat(requeued.requestedById()).isEqualTo(STAFF_ID);
            assertThat(jobs.findById("done").orElseThrow().status()).isEqualTo(TranscriptionJobStatus.QUEUED);
            assertThat(jobs.staffClipRequests(STAFF_ID, NOW, 10)).containsExactly(later);
            assertThat(jobs.countClipsRequestedAutomatically(STAFF_ID, NOW)).isZero();
        }
    }

    @SqlContractTest
    void theClipsAStaffMemberRequestedAreListedOnceNewestFirstUpToTheLimit(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip-a");
            prepare(database, "clip-b");
            prepare(database, "clip-c");
            prepare(database, "clip-d");
            database.unitOfWork().write(() -> {
                jobs.enqueue(byStaff("a-0", "clip-a", 0, STAFF_ID, NOW.minusSeconds(300)));
                jobs.enqueue(byStaff("a-1", "clip-a", 1, STAFF_ID, NOW.minusSeconds(100)));
                jobs.enqueue(byStaff("b-0", "clip-b", 0, STAFF_ID, NOW.minusSeconds(200)));
                jobs.enqueue(byStaff("c-0", "clip-c", 0, STAFF_ID, NOW.minusSeconds(4_000)));
                jobs.enqueue(byStaff("d-0", "clip-d", 0, "staff-2", NOW));
            });

            assertThat(jobs.staffClipRequests(STAFF_ID, NOW.minusSeconds(3_600), 10))
                .containsExactly(NOW.minusSeconds(100), NOW.minusSeconds(200));
            assertThat(jobs.staffClipRequests(STAFF_ID, NOW.minusSeconds(3_600), 1)).containsExactly(NOW.minusSeconds(100));
            assertThat(jobs.staffClipRequests("s".repeat(300), NOW.minusSeconds(3_600), 10)).isEmpty();
        }
    }

    private static TranscriptionJob byStaff(String id, String clipId, int track, String staffId, Instant createdAt) {
        return queued(id, clipId, track, createdAt).toBuilder()
            .requestedBy(TranscriptionRequester.STAFF)
            .requestedById(staffId)
            .build();
    }

    @SqlContractTest
    void submittedSpeechAddsUpAcrossRetriesAndRequeues(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            database.unitOfWork().write(() -> jobs.enqueue(queued("job", "clip", 0, NOW)));
            database.unitOfWork().write(() -> jobs.claim(jobs.findById("job").orElseThrow(), NOW.plus(LEASE), NOW));
            database.unitOfWork().write(() -> jobs.retryLater("job", 1, true, "TIMEOUT", 500, NOW, NOW));
            database.unitOfWork().write(() -> jobs.claim(jobs.findById("job").orElseThrow(), NOW.plus(LEASE), NOW));
            database.unitOfWork().write(() -> jobs.finish("job", 2, done(1_000), NOW));
            database.unitOfWork().write(() -> jobs.requeue("job", TranscriptionRequester.STAFF, STAFF_ID, true, NOW));

            assertThat(jobs.submittedForClip("clip")).isEqualTo(1_500);
            database.unitOfWork().write(() -> jobs.claim(jobs.findById("job").orElseThrow(), NOW.plus(LEASE), NOW));
            database.unitOfWork().write(() -> jobs.finish("job", 1, done(2_000), NOW));
            assertThat(jobs.submittedForClip("clip")).isEqualTo(3_500);
        }
    }

    @SqlContractTest
    void speechIsReservedOnlyWhileAJobRuns(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            database.unitOfWork().write(() -> {
                jobs.enqueue(queued("first", "clip", 0, NOW));
                jobs.enqueue(queued("second", "clip", 1, NOW));
            });
            for (String id : List.of("first", "second")) {
                database.unitOfWork().write(() -> jobs.claim(jobs.findById(id).orElseThrow(), NOW.plus(LEASE), NOW));
                database.unitOfWork().write(() -> jobs.renew(id, 1, 700, NOW.plus(LEASE), NOW));
            }
            assertThat(jobs.reservedForClip("clip")).isEqualTo(1_400);

            database.unitOfWork().write(() -> jobs.finish("first", 1, done(700), NOW));
            assertThat(jobs.reservedForClip("clip")).isEqualTo(700);
            assertThat(jobs.submittedForClip("clip")).isEqualTo(700);

            Instant expired = NOW.plus(LEASE);
            database.unitOfWork().write(() -> jobs.claim(jobs.findById("second").orElseThrow(), expired.plus(LEASE), expired));
            assertThat(jobs.reservedForClip("clip")).isZero();

            database.unitOfWork().write(() -> jobs.renew("second", 2, 700, expired.plus(LEASE), expired));
            database.unitOfWork().write(() -> jobs.retryLater("second", 2, false, "BUSY", 0, expired, expired));
            assertThat(jobs.reservedForClip("clip")).isZero();
        }
    }

    @SqlContractTest
    void settledJobsAreCountedByStatusAndAge(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            database.unitOfWork().write(() -> {
                jobs.enqueue(queued("a", "clip", 0, NOW));
                jobs.enqueue(queued("b", "clip", 1, NOW));
                jobs.enqueue(queued("c", "clip", 2, NOW));
            });
            settle(database, jobs, "a", TranscriptionJobStatus.DONE);
            settle(database, jobs, "b", TranscriptionJobStatus.DONE);
            settle(database, jobs, "c", TranscriptionJobStatus.SKIPPED);

            assertThat(jobs.countSettledSince(TranscriptionJobStatus.DONE, NOW)).isEqualTo(2);
            assertThat(jobs.countSettledSince(TranscriptionJobStatus.SKIPPED, NOW)).isEqualTo(1);
            assertThat(jobs.countSettledSince(TranscriptionJobStatus.DONE, NOW.plusSeconds(1))).isZero();
        }
    }

    @SqlContractTest
    void tracksAreDeletedAndMovedWhenAClipIsRewritten(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            database.unitOfWork().write(() -> {
                jobs.enqueue(queued("a", "clip", 0, NOW));
                jobs.enqueue(queued("b", "clip", 1, NOW));
                jobs.enqueue(queued("c", "clip", 2, NOW));
            });

            database.unitOfWork().write(() -> {
                jobs.deleteTracks("clip", List.of(1));
                jobs.moveTrack("clip", 2, 1);
            });

            assertThat(jobs.findByClips(List.of("clip", "missing")).get("clip"))
                .extracting(TranscriptionJob::id, TranscriptionJob::trackIndex)
                .containsExactly(tuple("a", 0), tuple("c", 1));
        }
    }

    @SqlContractTest
    void aCandidateReadBeforeItsTrackMovedIsNotClaimed(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            database.unitOfWork().write(() -> jobs.enqueue(queued("job", "clip", 2, NOW)));
            TranscriptionJob candidate = jobs.findClaimable(TranscriptionLane.REPORT, NOW, 10).getFirst();
            database.unitOfWork().write(() -> jobs.moveTrack("clip", 2, 1));

            assertThat(database.unitOfWork().write(() -> jobs.claim(candidate, NOW.plus(LEASE), NOW))).isFalse();

            TranscriptionJob moved = jobs.findClaimable(TranscriptionLane.REPORT, NOW, 10).getFirst();
            assertThat(moved.trackIndex()).isEqualTo(1);
            assertThat(database.unitOfWork().write(() -> jobs.claim(moved, NOW.plus(LEASE), NOW))).isTrue();
        }
    }

    @SqlContractTest
    void aModelNameAsLongAsTheModelRuleAllowsIsStored(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqTranscriptionJobRepository jobs = prepare(database, "clip");
            String model = "m".repeat(TranscriptionCredentialRules.MAX_MODEL_LENGTH);
            database.unitOfWork().write(() -> {
                jobs.enqueue(queued("job", "clip", 0, NOW));
                jobs.claim(jobs.findById("job").orElseThrow(), NOW.plus(LEASE), NOW);
                jobs.finish("job", 1, new Settlement(TranscriptionJobStatus.DONE, "speaches", model, null, 1_000), NOW);
            });

            assertThat(jobs.findById("job").orElseThrow().model()).isEqualTo(model);
        }
    }

    private static void settle(SqlTestDatabase database, JooqTranscriptionJobRepository jobs, String id, TranscriptionJobStatus status) {
        database.unitOfWork().write(() -> {
            jobs.claim(jobs.findById(id).orElseThrow(), NOW.plus(LEASE), NOW);
            jobs.finish(id, 1, new Settlement(status, null, null, null, 0), NOW);
        });
    }

    private static Settlement done(long submittedMs) {
        return new Settlement(TranscriptionJobStatus.DONE, "speaches", "whisper", null, submittedMs);
    }

    private static TranscriptionJob queued(String id, String clipId, int track, Instant createdAt) {
        return TranscriptionJob.builder()
            .id(id)
            .clipId(clipId)
            .trackIndex(track)
            .lane(TranscriptionLane.REPORT)
            .status(TranscriptionJobStatus.QUEUED)
            .requestedBy(TranscriptionRequester.REPORT)
            .requestedAt(createdAt)
            .createdAt(createdAt)
            .updatedAt(createdAt)
            .build();
    }

    private static JooqTranscriptionJobRepository prepare(SqlTestDatabase database, String clipId) {
        JooqVoiceClipRepository clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
        database.unitOfWork().write(() -> clips.insert(clip(clipId)));
        return new JooqTranscriptionJobRepository(database.dsl(), database.insertIfAbsent());
    }

    static VoiceClip clip(String id) {
        return VoiceClip.builder()
            .id(id)
            .targetUuid("00000000-0000-4000-8000-000000000001")
            .serverName("survival")
            .storageKey("modl_instance/voice/" + id + ".modlvoice")
            .status(MediaStatus.PENDING)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW)
            .build();
    }
}
