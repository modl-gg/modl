package gg.modl.backend.voice.repository;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.retention.MediaCursor;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class JooqVoiceClipRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final Instant CLIP_START = NOW.minusSeconds(12);
    private static final String TARGET = "00000000-0000-4000-8000-000000000001";
    private static final String REPORTER = "00000000-0000-4000-8000-000000000002";
    private static final String BYSTANDER = "00000000-0000-4000-8000-000000000003";
    private static final String SOURCE_KEY = "modl_instance/voice/source.modlvoice";
    private static final String REPLACED_KEY = "modl_instance/voice/replaced.modlvoice";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void onlyOneClaimHoldsTheUploadAndCompletingRecordsTheValidatedClip(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            database.unitOfWork().write(() -> clips.insert(pending("clip", TARGET)));
            MediaUploadClaim first = new MediaUploadClaim("clip", NOW.plusSeconds(120));
            MediaUploadClaim second = new MediaUploadClaim("clip", NOW.plusSeconds(121));

            assertThat(database.unitOfWork().write(() -> clips.claimUpload(first, NOW))).isTrue();
            assertThat(database.unitOfWork().write(() -> clips.claimUpload(second, NOW.plusSeconds(1)))).isFalse();
            assertThat(database.unitOfWork().write(() -> clips.holdClaim(second))).isFalse();
            assertThat(database.unitOfWork().write(() -> clips.claimUpload(second, NOW.plusSeconds(120)))).isTrue();
            assertThat(database.unitOfWork().write(() -> clips.completeUpload(first, new UploadedFile(SOURCE_KEY, 900), validated("Target")))).isFalse();
            assertThat(database.unitOfWork().write(() -> clips.completeUpload(second, new UploadedFile(REPLACED_KEY, 900), validated("Target")))).isTrue();

            VoiceClip stored = clips.findById("clip").orElseThrow();
            assertThat(stored.status()).isEqualTo(MediaStatus.COMPLETE);
            assertThat(stored.fileSize()).isEqualTo(900);
            assertThat(stored.storageKey()).isEqualTo(REPLACED_KEY);
            assertThat(stored.trackCount()).isEqualTo(2);
            assertThat(stored.targetName()).isEqualTo("Target");
            assertThat(stored.startedAt()).isEqualTo(CLIP_START);
            assertThat(clips.speakers("clip")).extracting(VoiceClipSpeaker::speakerUuid).containsExactly(TARGET, REPORTER);
            assertThat(database.unitOfWork().write(() -> clips.failUpload(second))).isFalse();
        }
    }

    @SqlContractTest
    void aTargetNameLongerThanItsColumnIsNotStored(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            database.unitOfWork().write(() -> clips.insert(pending("clip", TARGET)));
            MediaUploadClaim claim = new MediaUploadClaim("clip", NOW.plusSeconds(120));
            database.unitOfWork().write(() -> clips.claimUpload(claim, NOW));

            assertThat(database.unitOfWork().write(() -> clips.completeUpload(claim, new UploadedFile(SOURCE_KEY, 900), validated("n".repeat(65))))).isTrue();

            assertThat(clips.findById("clip").orElseThrow().targetName()).isNull();
        }
    }

    @SqlContractTest
    void clipsInvolvingAPlayerArePagedByIdAcrossTargetAndSpeaker(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            complete(database, clips, "c1", TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET)));
            complete(database, clips, "c2", REPORTER, List.of(speaker(0, REPORTER, VoiceSpeakerRole.TARGET),
                speaker(1, TARGET, VoiceSpeakerRole.CONTEXT)));
            complete(database, clips, "c3", BYSTANDER, List.of(speaker(0, BYSTANDER, VoiceSpeakerRole.TARGET)));
            complete(database, clips, "c4", TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET),
                speaker(1, REPORTER, VoiceSpeakerRole.REPORTER)));
            complete(database, clips, "c5", REPORTER, List.of(speaker(0, REPORTER, VoiceSpeakerRole.TARGET),
                speaker(1, TARGET, VoiceSpeakerRole.REPORTER)));

            List<String> paged = new ArrayList<>();
            String after = null;
            while (true) {
                List<String> page = clips.findIdsInvolving(TARGET, after, 2);
                if (page.isEmpty()) {
                    break;
                }
                paged.addAll(page);
                after = page.getLast();
            }

            assertThat(paged).containsExactly("c1", "c2", "c4", "c5");
            assertThat(clips.findIdsInvolving(BYSTANDER, null, 10)).containsExactly("c3");
            assertThat(clips.findIdsInvolving("x".repeat(37), null, 10)).isEmpty();
        }
    }

    @SqlContractTest
    void aPlayerWhoRequestedAClipIsInvolvedUntilTheRequesterIsForgotten(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            database.unitOfWork().write(() -> {
                clips.insert(pending("asked", TARGET).toBuilder().requesterId(BYSTANDER).build());
                clips.insert(pending("staff", TARGET).toBuilder().requesterKind(CaptureRequesterKind.BACKEND).requesterId(BYSTANDER).build());
            });

            assertThat(clips.findIdsInvolving(BYSTANDER, null, 10)).containsExactly("asked");
            assertThat(database.unitOfWork().write(() -> clips.forgetRequester("staff", BYSTANDER))).isFalse();
            assertThat(database.unitOfWork().write(() -> clips.forgetRequester("asked", BYSTANDER))).isTrue();
            assertThat(database.unitOfWork().write(() -> clips.forgetRequester("asked", BYSTANDER))).isFalse();

            assertThat(clips.findById("asked").orElseThrow().requesterId()).isNull();
            assertThat(clips.findById("staff").orElseThrow().requesterId()).isEqualTo(BYSTANDER);
            assertThat(clips.findIdsInvolving(BYSTANDER, null, 10)).isEmpty();
        }
    }

    @SqlContractTest
    void aSwapThatForgetsTheRequesterClearsItWithTheNewFile(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            MediaUploadClaim claim = new MediaUploadClaim("clip", NOW.plusSeconds(120));
            database.unitOfWork().write(() -> {
                clips.insert(pending("clip", TARGET).toBuilder().requesterId(REPORTER).build());
                clips.claimUpload(claim, NOW);
                clips.completeUpload(claim, new UploadedFile(SOURCE_KEY, 900), validated("Target"));
            });
            List<VoiceClipSpeaker> targetOnly = List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET));

            assertThat(database.unitOfWork().write(() -> clips.swapArchive(new VoiceArchiveSwap("clip", SOURCE_KEY,
                "modl_instance/voice/purged.modlvoice", 400, "b".repeat(64), 2_000, targetOnly, null, REPORTER)))).isTrue();

            assertThat(clips.findById("clip").orElseThrow().requesterId()).isNull();
            assertThat(clips.findIdsInvolving(REPORTER, null, 10)).isEmpty();
        }
    }

    @SqlContractTest
    void anArchiveSwapNeedsTheExpectedFileAndReplacesTheSpeakers(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            complete(database, clips, "clip", TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET),
                speaker(1, REPORTER, VoiceSpeakerRole.REPORTER), speaker(2, BYSTANDER, VoiceSpeakerRole.CONTEXT)));
            List<VoiceClipSpeaker> kept = List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET),
                speaker(1, BYSTANDER, VoiceSpeakerRole.CONTEXT));

            assertThat(database.unitOfWork().write(() -> clips.swapArchive(swap("modl_instance/voice/other.modlvoice",
                "modl_instance/voice/purged.modlvoice", kept, null)))).isFalse();
            assertThat(database.unitOfWork().write(() -> clips.swapArchive(swap(SOURCE_KEY,
                "modl_instance/voice/purged.modlvoice", kept, null)))).isTrue();

            VoiceClip purged = clips.findById("clip").orElseThrow();
            assertThat(purged.storageKey()).isEqualTo("modl_instance/voice/purged.modlvoice");
            assertThat(purged.trackCount()).isEqualTo(2);
            assertThat(purged.sha256()).isEqualTo("b".repeat(64));
            assertThat(purged.minimizedAt()).isNull();
            assertThat(clips.speakers("clip")).extracting(VoiceClipSpeaker::speakerUuid).containsExactly(TARGET, BYSTANDER);
            assertThat(clips.findIdsInvolving(REPORTER, null, 10)).isEmpty();
        }
    }

    @SqlContractTest
    void aClipIsMinimizedOnlyOnce(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            complete(database, clips, "clip", TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET),
                speaker(1, REPORTER, VoiceSpeakerRole.REPORTER)));
            List<VoiceClipSpeaker> targetOnly = List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET));
            Instant minimized = NOW.plusSeconds(60);

            assertThat(database.unitOfWork().write(() -> clips.swapArchive(swap(SOURCE_KEY,
                "modl_instance/voice/minimized.modlvoice", targetOnly, minimized)))).isTrue();
            assertThat(database.unitOfWork().write(() -> clips.swapArchive(swap("modl_instance/voice/minimized.modlvoice",
                "modl_instance/voice/again.modlvoice", targetOnly, NOW.plusSeconds(120))))).isFalse();

            VoiceClip stored = clips.findById("clip").orElseThrow();
            assertThat(stored.minimizedAt()).isEqualTo(minimized);
            assertThat(stored.storageKey()).isEqualTo("modl_instance/voice/minimized.modlvoice");
        }
    }

    @SqlContractTest
    void theShareFileIsSetOnceClearedOnceAndListedByClip(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            complete(database, clips, "c1", TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET)));
            complete(database, clips, "c2", TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET)));
            complete(database, clips, "c3", TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET)));

            assertThat(database.unitOfWork().write(() -> {
                clips.lockForShare("c1");
                return clips.setShareStorageKey("c1", null, "modl_instance/voice/shared-1.modlvoice");
            })).isTrue();
            assertThat(database.unitOfWork().write(() -> clips.setShareStorageKey("c1", null, "modl_instance/voice/shared-x.modlvoice")))
                .isFalse();
            database.unitOfWork().write(() -> clips.setShareStorageKey("c3", null, "modl_instance/voice/shared-3.modlvoice"));

            assertThat(clips.findById("c1").orElseThrow().shareStorageKey()).isEqualTo("modl_instance/voice/shared-1.modlvoice");
            assertThat(database.unitOfWork().write(() -> clips.setShareStorageKey("c3", "modl_instance/voice/other.modlvoice",
                "modl_instance/voice/shared-4.modlvoice"))).isFalse();
            assertThat(database.unitOfWork().write(() -> clips.setShareStorageKey("c3", "modl_instance/voice/shared-3.modlvoice",
                "modl_instance/voice/shared-4.modlvoice"))).isTrue();
            assertThat(clips.findById("c3").orElseThrow().shareStorageKey()).isEqualTo("modl_instance/voice/shared-4.modlvoice");
            assertThat(clips.findIdsWithShareFile(null, 1)).containsExactly("c1");
            assertThat(clips.findIdsWithShareFile("c1", 10)).containsExactly("c3");

            assertThat(database.unitOfWork().write(() -> clips.clearShareStorageKey("c1")))
                .contains("modl_instance/voice/shared-1.modlvoice");
            assertThat(database.unitOfWork().write(() -> clips.clearShareStorageKey("c1"))).isEmpty();
            assertThat(database.unitOfWork().write(() -> clips.clearShareStorageKey("missing"))).isEmpty();
            assertThat(clips.findIdsWithShareFile(null, 10)).containsExactly("c3");
        }
    }

    @SqlContractTest
    void onlyACompleteClipCanBePreservedAndDeletionRemovesItsSpeakers(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            database.unitOfWork().write(() -> clips.insert(pending("pending", TARGET)));
            complete(database, clips, "clip", TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET)));

            assertThat(database.unitOfWork().write(() -> clips.setPreserved("pending", "Owner", "appeal", NOW))).isFalse();
            assertThat(database.unitOfWork().write(() -> clips.setPreserved("clip", "Owner", "appeal", NOW))).isTrue();
            assertThat(clips.findPreservedAmong(List.of("pending", "clip", "missing"))).containsExactly("clip");

            assertThat(database.unitOfWork().write(() -> {
                assertThat(clips.lockForDeletion(List.of("clip", "pending"))).extracting(VoiceClip::id).containsExactly("clip", "pending");
                return clips.deleteByIds(List.of("clip", "pending"));
            })).isEqualTo(2L);
            assertThat(clips.speakers("clip")).isEmpty();
            assertThat(clips.findByIds(List.of("clip", "pending"))).isEmpty();
        }
    }

    @SqlContractTest
    void unusableClipsAreFailedOnesAndPendingOnesNoConfirmIsValidating(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            Instant cutoff = NOW.plusSeconds(10);
            database.unitOfWork().write(() -> {
                List.of("a-pending", "b-failed", "c-lapsed", "d-validating").forEach(id -> clips.insert(pending(id, TARGET)));
                clips.insert(pending("e-later", TARGET).toBuilder().createdAt(cutoff).build());
                MediaUploadClaim refused = new MediaUploadClaim("b-failed", NOW.plusSeconds(120));
                clips.claimUpload(refused, NOW);
                clips.failUpload(refused);
                clips.claimUpload(new MediaUploadClaim("c-lapsed", cutoff), NOW);
                clips.claimUpload(new MediaUploadClaim("d-validating", cutoff.plusMillis(1)), NOW);
            });
            complete(database, clips, "f-complete", TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET)));

            List<VoiceClip> first = clips.findUnusable(cutoff, null, 2);
            assertThat(first).extracting(VoiceClip::id).containsExactly("a-pending", "b-failed");
            assertThat(clips.findUnusable(cutoff, cursorOf(first.getLast()), 2)).extracting(VoiceClip::id).containsExactly("c-lapsed");
        }
    }

    @SqlContractTest
    void completedClipsArePagedOldestFirstWithAUniqueTieBreak(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceClipRepository clips = clips(database);
            List.of("c", "a", "b").forEach(id -> complete(database, clips, id, TARGET, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET))));
            database.unitOfWork().write(() -> clips.insert(pending("pending", TARGET)));

            List<VoiceClip> first = clips.findCompletedBefore(NOW.plusMillis(1), null, 2);

            assertThat(first).extracting(VoiceClip::id).containsExactly("a", "b");
            assertThat(clips.findCompletedBefore(NOW.plusMillis(1), cursorOf(first.getLast()), 2)).extracting(VoiceClip::id)
                .containsExactly("c");
            assertThat(clips.findCompletedBefore(NOW, null, 2)).isEmpty();
        }
    }

    private static MediaCursor cursorOf(VoiceClip clip) {
        return new MediaCursor(clip.createdAt(), clip.id());
    }

    private static JooqVoiceClipRepository clips(SqlTestDatabase database) {
        return new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
    }

    private static void complete(SqlTestDatabase database, JooqVoiceClipRepository clips, String id, String targetUuid,
                                 List<VoiceClipSpeaker> speakers) {
        MediaUploadClaim claim = new MediaUploadClaim(id, NOW.plusSeconds(120));
        database.unitOfWork().write(() -> {
            clips.insert(pending(id, targetUuid));
            clips.claimUpload(claim, NOW);
            clips.completeUpload(claim, new UploadedFile(SOURCE_KEY, 900), new ValidatedVoiceClip("a".repeat(64), CLIP_START, 2_000, 1, speakers, null));
        });
    }

    private static VoiceArchiveSwap swap(String expectedKey, String newKey, List<VoiceClipSpeaker> speakers,
                                         @Nullable Instant minimizedAt) {
        return new VoiceArchiveSwap("clip", expectedKey, newKey, 400, "b".repeat(64), 2_000, speakers, minimizedAt, null);
    }

    private static ValidatedVoiceClip validated(String targetName) {
        return new ValidatedVoiceClip("a".repeat(64), CLIP_START, 2_000, 1, List.of(speaker(0, TARGET, VoiceSpeakerRole.TARGET),
            speaker(1, REPORTER, VoiceSpeakerRole.REPORTER)), targetName);
    }

    private static VoiceClipSpeaker speaker(int index, String uuid, VoiceSpeakerRole role) {
        return new VoiceClipSpeaker(index, uuid, role, 400);
    }

    private static VoiceClip pending(String id, String targetUuid) {
        return VoiceClip.builder()
            .id(id)
            .targetUuid(targetUuid)
            .serverName("survival")
            .storageKey(id.equals("clip") ? SOURCE_KEY : "modl_instance/voice/" + id + ".modlvoice")
            .status(MediaStatus.PENDING)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW)
            .build();
    }
}
