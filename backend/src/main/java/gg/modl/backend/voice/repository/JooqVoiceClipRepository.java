package gg.modl.backend.voice.repository;

import static gg.modl.backend.database.jooq.Tables.VOICE_CLIPS;
import static gg.modl.backend.database.jooq.Tables.VOICE_CLIP_SPEAKERS;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

import gg.modl.backend.database.ChildRows;
import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.Keyset;
import gg.modl.backend.database.jooq.tables.records.VoiceClipSpeakersRecord;
import gg.modl.backend.database.jooq.tables.records.VoiceClipsRecord;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitFrame;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.retention.MediaCursor;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Select;
import org.jooq.SelectForUpdateStep;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqVoiceClipRepository implements VoiceClipRepository {
    private static final int MAX_PAGE = 500;

    private final DSLContext dsl;
    private final DatabaseDialect dialect;
    private final ChildRows childRows;

    @Override
    public void insert(VoiceClip clip) {
        VoiceClipsRecord row = new VoiceClipsRecord();
        row.setId(TextLimits.require(VOICE_CLIPS.ID, clip.id()));
        row.setTargetUuid(TextLimits.require(VOICE_CLIPS.TARGET_UUID, clip.targetUuid()));
        row.setTargetName(TextLimits.requireIfPresent(VOICE_CLIPS.TARGET_NAME, clip.targetName()));
        row.setServerName(TextLimits.require(VOICE_CLIPS.SERVER_NAME, clip.serverName()));
        row.setMcVersion(TextLimits.requireIfPresent(VOICE_CLIPS.MC_VERSION, clip.mcVersion()));
        row.setFileSize(clip.fileSize());
        row.setDurationMs(clip.durationMs());
        row.setTrackCount(clip.trackCount());
        row.setStorageKey(TextLimits.requireIfPresent(VOICE_CLIPS.STORAGE_KEY, clip.storageKey()));
        row.setStatus(TextLimits.require(VOICE_CLIPS.STATUS, clip.status().id()));
        row.setFormatVersion(clip.formatVersion());
        row.setSha256(TextLimits.requireIfPresent(VOICE_CLIPS.SHA256, clip.sha256()));
        row.setUploaderKeyId(TextLimits.requireIfPresent(VOICE_CLIPS.UPLOADER_KEY_ID, clip.uploaderKeyId()));
        row.setUploaderScope(clip.uploaderScope().name());
        row.setCaptureRequestId(TextLimits.requireIfPresent(VOICE_CLIPS.CAPTURE_REQUEST_ID, clip.captureRequestId()));
        row.setReason(clip.reason().name());
        row.setRequesterKind(TextLimits.require(VOICE_CLIPS.REQUESTER_KIND, clip.requesterKind().name()));
        row.setRequesterId(TextLimits.requireIfPresent(VOICE_CLIPS.REQUESTER_ID, clip.requesterId()));
        row.setVoicePlugin(clip.voicePlugin().name());
        row.setVoicePluginVersion(TextLimits.requireIfPresent(VOICE_CLIPS.VOICE_PLUGIN_VERSION, clip.voicePluginVersion()));
        row.setCreatedAt(clip.createdAt());
        dsl.insertInto(VOICE_CLIPS).set(row).execute();
    }

    @Override
    public Optional<VoiceClip> findById(String clipId) {
        if (!TextLimits.canMatch(VOICE_CLIPS.ID, clipId)) {
            return Optional.empty();
        }
        return dsl.selectFrom(VOICE_CLIPS).where(VOICE_CLIPS.ID.eq(clipId)).fetchOptional().map(JooqVoiceClipRepository::toClip);
    }

    @Override
    public List<VoiceClip> findByIds(Collection<String> clipIds) {
        return InClauseChunks.<String, VoiceClip>collect(matchable(clipIds), chunk -> dsl.selectFrom(VOICE_CLIPS)
            .where(VOICE_CLIPS.ID.in(chunk))
            .orderBy(VOICE_CLIPS.ID)
            .fetch(JooqVoiceClipRepository::toClip));
    }

    @Override
    public boolean claimUpload(MediaUploadClaim claim, Instant now) {
        return dsl.update(VOICE_CLIPS)
            .set(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT, claim.leaseExpiresAt())
            .where(VOICE_CLIPS.ID.eq(claim.mediaId()))
            .and(VOICE_CLIPS.STATUS.eq(MediaStatus.PENDING.id()))
            .and(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT.isNull().or(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT.le(now)))
            .execute() == 1;
    }

    @Override
    public boolean holdClaim(MediaUploadClaim claim) {
        return dsl.update(VOICE_CLIPS)
            .set(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT, claim.leaseExpiresAt())
            .where(heldBy(claim))
            .execute() == 1;
    }

    @Override
    public boolean completeUpload(MediaUploadClaim claim, UploadedFile file, ValidatedVoiceClip validated) {
        boolean completed = dsl.update(VOICE_CLIPS)
            .set(VOICE_CLIPS.STATUS, MediaStatus.COMPLETE.id())
            .set(VOICE_CLIPS.STORAGE_KEY, TextLimits.require(VOICE_CLIPS.STORAGE_KEY, file.storageKey()))
            .set(VOICE_CLIPS.FILE_SIZE, file.size())
            .set(VOICE_CLIPS.FORMAT_VERSION, validated.formatVersion())
            .set(VOICE_CLIPS.SHA256, validated.sha256())
            .set(VOICE_CLIPS.CLIP_STARTED_AT, validated.startedAt())
            .set(VOICE_CLIPS.DURATION_MS, validated.durationMs())
            .set(VOICE_CLIPS.TRACK_COUNT, validated.trackCount())
            .set(VOICE_CLIPS.TARGET_NAME, storableName(validated.targetName()))
            .setNull(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT)
            .where(heldBy(claim))
            .execute() == 1;
        if (completed) {
            replaceSpeakers(claim.mediaId(), validated.speakers());
        }
        return completed;
    }

    private void replaceSpeakers(String clipId, List<VoiceClipSpeaker> speakers) {
        dsl.deleteFrom(VOICE_CLIP_SPEAKERS).where(VOICE_CLIP_SPEAKERS.CLIP_ID.eq(clipId)).execute();
        for (VoiceClipSpeaker speaker : speakers) {
            VoiceClipSpeakersRecord row = new VoiceClipSpeakersRecord();
            row.setClipId(clipId);
            row.setTrackIndex(speaker.trackIndex());
            row.setSpeakerUuid(TextLimits.require(VOICE_CLIP_SPEAKERS.SPEAKER_UUID, speaker.speakerUuid()));
            row.setRole(speaker.role().name());
            row.setSpeechMs(speaker.speechMs());
            dsl.insertInto(VOICE_CLIP_SPEAKERS).set(row).execute();
        }
    }

    @Override
    public boolean failUpload(MediaUploadClaim claim) {
        return dsl.update(VOICE_CLIPS)
            .set(VOICE_CLIPS.STATUS, MediaStatus.FAILED.id())
            .setNull(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT)
            .where(heldBy(claim))
            .execute() == 1;
    }

    @Override
    public boolean releaseUpload(MediaUploadClaim claim) {
        return dsl.update(VOICE_CLIPS)
            .setNull(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT)
            .where(heldBy(claim))
            .execute() == 1;
    }

    private static Condition heldBy(MediaUploadClaim claim) {
        return VOICE_CLIPS.ID.eq(claim.mediaId())
            .and(VOICE_CLIPS.STATUS.eq(MediaStatus.PENDING.id()))
            .and(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT.eq(claim.leaseExpiresAt()));
    }

    @Override
    public List<VoiceClipSpeaker> speakers(String clipId) {
        if (!TextLimits.canMatch(VOICE_CLIP_SPEAKERS.CLIP_ID, clipId)) {
            return List.of();
        }
        return dsl.selectFrom(VOICE_CLIP_SPEAKERS)
            .where(VOICE_CLIP_SPEAKERS.CLIP_ID.eq(clipId))
            .orderBy(VOICE_CLIP_SPEAKERS.TRACK_INDEX)
            .fetch(JooqVoiceClipRepository::toSpeaker);
    }

    @Override
    public Map<String, List<VoiceClipSpeaker>> speakersOf(Collection<String> clipIds) {
        return InClauseChunks.<String, VoiceClipSpeakersRecord>collect(matchable(clipIds), chunk -> dsl.selectFrom(VOICE_CLIP_SPEAKERS)
                .where(VOICE_CLIP_SPEAKERS.CLIP_ID.in(chunk))
                .orderBy(VOICE_CLIP_SPEAKERS.CLIP_ID, VOICE_CLIP_SPEAKERS.TRACK_INDEX)
                .fetch())
            .stream()
            .collect(groupingBy(VoiceClipSpeakersRecord::getClipId,
                mapping(JooqVoiceClipRepository::toSpeaker, toList())));
    }

    @Override
    public List<String> findIdsInvolving(String playerUuid, @Nullable String afterId, int limit) {
        if (!TextLimits.canMatch(VOICE_CLIPS.TARGET_UUID, playerUuid)) {
            return List.of();
        }
        Condition asTarget = VOICE_CLIPS.TARGET_UUID.eq(playerUuid);
        Condition asSpeaker = VOICE_CLIP_SPEAKERS.SPEAKER_UUID.eq(playerUuid);
        Condition asRequester = requestedBy(playerUuid);
        if (afterId != null) {
            asTarget = asTarget.and(VOICE_CLIPS.ID.gt(afterId));
            asSpeaker = asSpeaker.and(VOICE_CLIP_SPEAKERS.CLIP_ID.gt(afterId));
            asRequester = asRequester.and(VOICE_CLIPS.ID.gt(afterId));
        }
        return dsl.select(VOICE_CLIPS.ID).from(VOICE_CLIPS)
            .where(asTarget)
            .union(DSL.select(VOICE_CLIP_SPEAKERS.CLIP_ID).from(VOICE_CLIP_SPEAKERS)
                .where(asSpeaker))
            .union(DSL.select(VOICE_CLIPS.ID).from(VOICE_CLIPS)
                .where(asRequester))
            .orderBy(DSL.field(VOICE_CLIPS.ID.getUnqualifiedName()))
            .limit(Math.clamp(limit, 1, MAX_PAGE))
            .fetch(0, String.class);
    }

    @Override
    public List<VoiceClip> findUnusable(Instant cutoff, @Nullable MediaCursor after, int limit) {
        return page(VOICE_CLIPS.STATUS.in(MediaStatus.PENDING.id(), MediaStatus.FAILED.id())
            .and(VOICE_CLIPS.CREATED_AT.lt(cutoff))
            .and(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT.isNull().or(VOICE_CLIPS.VALIDATION_LEASE_EXPIRES_AT.le(cutoff))), after, limit);
    }

    @Override
    public List<VoiceClip> findCompletedBefore(Instant cutoff, @Nullable MediaCursor after, int limit) {
        return page(VOICE_CLIPS.STATUS.eq(MediaStatus.COMPLETE.id()).and(VOICE_CLIPS.CREATED_AT.lt(cutoff)), after, limit);
    }

    @Override
    public List<VoiceClip> findOldestComplete(@Nullable MediaCursor after, int limit) {
        return page(VOICE_CLIPS.STATUS.eq(MediaStatus.COMPLETE.id()), after, limit);
    }

    private List<VoiceClip> page(Condition condition, @Nullable MediaCursor after, int limit) {
        return dsl.selectFrom(VOICE_CLIPS)
            .where(after == null ? condition
                : condition.and(Keyset.after(VOICE_CLIPS.CREATED_AT, after.createdAt(), VOICE_CLIPS.ID, after.id())))
            .orderBy(VOICE_CLIPS.CREATED_AT, VOICE_CLIPS.ID)
            .limit(Math.clamp(limit, 1, MAX_PAGE))
            .fetch(JooqVoiceClipRepository::toClip);
    }

    @Override
    public Set<String> findPreservedAmong(Collection<String> clipIds) {
        return Set.copyOf(InClauseChunks.<String, String>collect(matchable(clipIds), chunk -> dsl.select(VOICE_CLIPS.ID)
            .from(VOICE_CLIPS)
            .where(VOICE_CLIPS.ID.in(chunk))
            .and(VOICE_CLIPS.PRESERVED_AT.isNotNull())
            .fetch(VOICE_CLIPS.ID)));
    }

    @Override
    public Optional<VoiceClip> lockById(String clipId) {
        return lockForDeletion(List.of(clipId)).stream().findFirst();
    }

    @Override
    public List<VoiceClip> lockForDeletion(Collection<String> clipIds) {
        UnitFrame.requireWrite();
        return InClauseChunks.<String, VoiceClip>collect(matchable(clipIds), chunk -> lockingOnExternal(dsl.selectFrom(VOICE_CLIPS)
                .where(VOICE_CLIPS.ID.in(chunk))
                .orderBy(VOICE_CLIPS.ID))
            .fetchInto(VoiceClipsRecord.class)
            .stream().map(JooqVoiceClipRepository::toClip).toList());
    }

    private Select<VoiceClipsRecord> lockingOnExternal(SelectForUpdateStep<VoiceClipsRecord> query) {
        return dialect.isExternal() ? query.forUpdate() : query;
    }

    @Override
    public long deleteByIds(Collection<String> clipIds) {
        List<String> ids = matchable(clipIds);
        InClauseChunks.<String>sum(ids, chunk -> dsl.deleteFrom(VOICE_CLIP_SPEAKERS).where(VOICE_CLIP_SPEAKERS.CLIP_ID.in(chunk)).execute());
        return InClauseChunks.<String>sum(ids, chunk -> dsl.deleteFrom(VOICE_CLIPS).where(VOICE_CLIPS.ID.in(chunk)).execute());
    }

    @Override
    public List<String> findIdsByStorageKeys(Collection<String> storageKeys) {
        List<String> keys = storageKeys.stream().filter(key -> TextLimits.canMatch(VOICE_CLIPS.STORAGE_KEY, key)).distinct().toList();
        return InClauseChunks.<String, String>collect(keys, chunk -> dsl.select(VOICE_CLIPS.ID)
            .from(VOICE_CLIPS)
            .where(VOICE_CLIPS.STORAGE_KEY.in(chunk))
            .orderBy(VOICE_CLIPS.ID)
            .fetch(VOICE_CLIPS.ID));
    }

    @Override
    public boolean setPreserved(String clipId, @Nullable String preservedBy, @Nullable String reason, @Nullable Instant preservedAt) {
        return dsl.update(VOICE_CLIPS)
            .set(VOICE_CLIPS.PRESERVED_BY, TextLimits.requireIfPresent(VOICE_CLIPS.PRESERVED_BY, preservedBy))
            .set(VOICE_CLIPS.PRESERVED_REASON, TextLimits.requireIfPresent(VOICE_CLIPS.PRESERVED_REASON, reason))
            .set(VOICE_CLIPS.PRESERVED_AT, preservedAt)
            .where(VOICE_CLIPS.ID.eq(clipId))
            .and(VOICE_CLIPS.STATUS.eq(MediaStatus.COMPLETE.id()))
            .execute() == 1;
    }

    @Override
    public boolean swapArchive(VoiceArchiveSwap swap) {
        var update = dsl.update(VOICE_CLIPS)
            .set(VOICE_CLIPS.STORAGE_KEY, TextLimits.require(VOICE_CLIPS.STORAGE_KEY, swap.storageKey()))
            .set(VOICE_CLIPS.FILE_SIZE, swap.fileSize())
            .set(VOICE_CLIPS.SHA256, swap.sha256())
            .set(VOICE_CLIPS.DURATION_MS, swap.durationMs())
            .set(VOICE_CLIPS.TRACK_COUNT, swap.speakers().size());
        Condition current = VOICE_CLIPS.ID.eq(swap.clipId())
            .and(VOICE_CLIPS.STORAGE_KEY.eq(swap.expectedStorageKey()))
            .and(VOICE_CLIPS.STATUS.eq(MediaStatus.COMPLETE.id()));
        Instant minimizedAt = swap.minimizedAt();
        boolean swapped = minimizedAt == null
            ? update.where(current).execute() == 1
            : update.set(VOICE_CLIPS.MINIMIZED_AT, minimizedAt).where(current.and(VOICE_CLIPS.MINIMIZED_AT.isNull())).execute() == 1;
        if (swapped) {
            replaceSpeakers(swap.clipId(), swap.speakers());
            String forgotten = swap.forgottenRequester();
            if (forgotten != null) {
                forgetRequester(swap.clipId(), forgotten);
            }
        }
        return swapped;
    }

    @Override
    public boolean forgetRequester(String clipId, String requesterUuid) {
        if (!TextLimits.canMatch(VOICE_CLIPS.REQUESTER_ID, requesterUuid)) {
            return false;
        }
        return dsl.update(VOICE_CLIPS)
            .setNull(VOICE_CLIPS.REQUESTER_ID)
            .where(VOICE_CLIPS.ID.eq(clipId))
            .and(requestedBy(requesterUuid))
            .execute() == 1;
    }

    private static Condition requestedBy(String playerUuid) {
        return VOICE_CLIPS.REQUESTER_ID.eq(playerUuid).and(VOICE_CLIPS.REQUESTER_KIND.eq(CaptureRequesterKind.CORE.name()));
    }

    @Override
    public void lockForShare(String clipId) {
        childRows.lockRow(VOICE_CLIPS, VOICE_CLIPS.ID, TextLimits.require(VOICE_CLIPS.ID, clipId));
    }

    @Override
    public boolean setShareStorageKey(String clipId, @Nullable String replacedKey, String storageKey) {
        Condition replaceable = VOICE_CLIPS.SHARE_STORAGE_KEY.isNull();
        if (replacedKey != null) {
            replaceable = replaceable.or(VOICE_CLIPS.SHARE_STORAGE_KEY.eq(replacedKey));
        }
        return dsl.update(VOICE_CLIPS)
            .set(VOICE_CLIPS.SHARE_STORAGE_KEY, TextLimits.require(VOICE_CLIPS.SHARE_STORAGE_KEY, storageKey))
            .where(VOICE_CLIPS.ID.eq(clipId))
            .and(replaceable)
            .execute() == 1;
    }

    @Override
    public Optional<String> clearShareStorageKey(String clipId) {
        UnitFrame.requireWrite();
        Optional<String> current = findById(clipId).map(VoiceClip::shareStorageKey);
        if (current.isEmpty()) {
            return Optional.empty();
        }
        boolean cleared = dsl.update(VOICE_CLIPS)
            .setNull(VOICE_CLIPS.SHARE_STORAGE_KEY)
            .where(VOICE_CLIPS.ID.eq(clipId))
            .and(VOICE_CLIPS.SHARE_STORAGE_KEY.eq(current.get()))
            .execute() == 1;
        return cleared ? current : Optional.empty();
    }

    @Override
    public List<String> findIdsWithShareFile(@Nullable String afterId, int limit) {
        Condition withFile = VOICE_CLIPS.SHARE_STORAGE_KEY.isNotNull();
        return dsl.select(VOICE_CLIPS.ID).from(VOICE_CLIPS)
            .where(afterId == null ? withFile : withFile.and(VOICE_CLIPS.ID.gt(afterId)))
            .orderBy(VOICE_CLIPS.ID)
            .limit(Math.clamp(limit, 1, MAX_PAGE))
            .fetch(VOICE_CLIPS.ID);
    }

    private static @Nullable String storableName(@Nullable String name) {
        return TextLimits.canMatch(VOICE_CLIPS.TARGET_NAME, name) ? name : null;
    }

    private static List<String> matchable(Collection<String> clipIds) {
        return clipIds.stream().filter(id -> TextLimits.canMatch(VOICE_CLIPS.ID, id)).distinct().sorted().toList();
    }

    private static VoiceClipSpeaker toSpeaker(VoiceClipSpeakersRecord row) {
        return new VoiceClipSpeaker(row.getTrackIndex(), row.getSpeakerUuid(), VoiceSpeakerRole.valueOf(row.getRole()),
            row.getSpeechMs() == null ? 0 : row.getSpeechMs());
    }

    private static VoiceClip toClip(VoiceClipsRecord row) {
        return VoiceClip.builder()
            .id(row.getId())
            .targetUuid(row.getTargetUuid())
            .targetName(row.getTargetName())
            .serverName(row.getServerName())
            .mcVersion(row.getMcVersion())
            .fileSize(row.getFileSize() == null ? 0L : row.getFileSize())
            .durationMs(row.getDurationMs() == null ? 0 : row.getDurationMs())
            .trackCount(row.getTrackCount() == null ? 0 : row.getTrackCount())
            .storageKey(row.getStorageKey())
            .status(MediaStatus.fromId(row.getStatus()).orElse(MediaStatus.FAILED))
            .formatVersion(row.getFormatVersion())
            .sha256(row.getSha256())
            .uploaderKeyId(row.getUploaderKeyId())
            .uploaderScope(ServerKeyScope.valueOf(row.getUploaderScope()))
            .captureRequestId(row.getCaptureRequestId())
            .reason(VoiceClipReason.valueOf(row.getReason()))
            .requesterKind(CaptureRequesterKind.valueOf(row.getRequesterKind()))
            .requesterId(row.getRequesterId())
            .voicePlugin(VoicePluginName.valueOf(row.getVoicePlugin()))
            .voicePluginVersion(row.getVoicePluginVersion())
            .preservedBy(row.getPreservedBy())
            .preservedReason(row.getPreservedReason())
            .preservedAt(row.getPreservedAt())
            .minimizedAt(row.getMinimizedAt())
            .shareStorageKey(row.getShareStorageKey())
            .createdAt(row.getCreatedAt())
            .recordedStart(row.getClipStartedAt())
            .build();
    }
}
