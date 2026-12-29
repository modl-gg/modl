package gg.modl.backend.replay.repository;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;

import gg.modl.backend.database.ChildRows;
import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.JsonColumns;
import gg.modl.backend.database.Keyset;
import gg.modl.backend.database.jooq.tables.records.ReplaysRecord;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitFrame;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.retention.MediaCursor;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.data.ReplayLabel;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Select;
import org.jooq.SelectForUpdateStep;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;

@Repository
@RequiredArgsConstructor
public class JooqReplayRepository implements ReplayRepository {
    private static final int MAX_LISTED = 100;
    private static final int MAX_PAGE = 500;
    private static final TypeReference<List<ReplayLabel>> LABELS = new TypeReference<>() {
    };
    private static final List<Field<?>> COLUMNS_WITHOUT_LABELS = List.of(REPLAYS.ID, REPLAYS.MC_VERSION, REPLAYS.TARGET_UUID,
        REPLAYS.TARGET_NAME, REPLAYS.FILE_SIZE, REPLAYS.FORMAT_VERSION, REPLAYS.STORAGE_KEY, REPLAYS.SHARE_STORAGE_KEY,
        REPLAYS.STATUS, REPLAYS.CREATED_AT);

    private final DSLContext dsl;
    private final JsonColumns jsonColumns;
    private final DatabaseDialect dialect;
    private final ChildRows childRows;

    @Override
    public void insert(ReplayDocument replay) {
        ReplaysRecord row = new ReplaysRecord();
        row.setId(TextLimits.require(REPLAYS.ID, replay.getId()));
        row.setMcVersion(TextLimits.requireIfPresent(REPLAYS.MC_VERSION, replay.getMcVersion()));
        row.setTargetUuid(TextLimits.requireIfPresent(REPLAYS.TARGET_UUID, replay.getTargetUuid()));
        row.setTargetName(TextLimits.requireIfPresent(REPLAYS.TARGET_NAME, replay.getTargetName()));
        row.setFileSize(replay.getFileSize());
        row.setFormatVersion(replay.getFormatVersion());
        row.setStorageKey(TextLimits.requireIfPresent(REPLAYS.STORAGE_KEY, replay.getStorageKey()));
        row.setStatus(TextLimits.require(REPLAYS.STATUS, replay.getStatus().id()));
        row.setLabelsJson(jsonColumns.writeIfPresent(replay.getLabels()));
        row.setCreatedAt(replay.getCreatedAt());
        dsl.insertInto(REPLAYS).set(row).execute();
    }

    @Override
    public void lockForShare(String replayId) {
        childRows.lockRow(REPLAYS, REPLAYS.ID, TextLimits.require(REPLAYS.ID, replayId));
    }

    @Override
    public boolean setShareStorageKey(String replayId, @Nullable String replacedKey, String storageKey) {
        Condition replaceable = REPLAYS.SHARE_STORAGE_KEY.isNull();
        if (replacedKey != null) {
            replaceable = replaceable.or(REPLAYS.SHARE_STORAGE_KEY.eq(replacedKey));
        }
        return dsl.update(REPLAYS)
            .set(REPLAYS.SHARE_STORAGE_KEY, TextLimits.require(REPLAYS.SHARE_STORAGE_KEY, storageKey))
            .where(REPLAYS.ID.eq(replayId))
            .and(replaceable)
            .execute() == 1;
    }

    @Override
    public Optional<String> clearShareStorageKey(String replayId) {
        UnitFrame.requireWrite();
        Optional<String> current = findById(replayId).map(ReplayDocument::getShareStorageKey);
        if (current.isEmpty()) {
            return Optional.empty();
        }
        boolean cleared = dsl.update(REPLAYS)
            .setNull(REPLAYS.SHARE_STORAGE_KEY)
            .where(REPLAYS.ID.eq(replayId))
            .and(REPLAYS.SHARE_STORAGE_KEY.eq(current.get()))
            .execute() == 1;
        return cleared ? current : Optional.empty();
    }

    @Override
    public List<String> findIdsWithShareFile(@Nullable String afterId, int limit) {
        Condition withFile = REPLAYS.SHARE_STORAGE_KEY.isNotNull();
        return dsl.select(REPLAYS.ID)
            .from(REPLAYS)
            .where(afterId == null ? withFile : withFile.and(REPLAYS.ID.gt(afterId)))
            .orderBy(REPLAYS.ID)
            .limit(Math.clamp(limit, 1, MAX_PAGE))
            .fetch(REPLAYS.ID);
    }

    @Override
    public boolean claimUpload(MediaUploadClaim claim, Instant now) {
        return dsl.update(REPLAYS)
            .set(REPLAYS.VALIDATION_LEASE_EXPIRES_AT, claim.leaseExpiresAt())
            .where(REPLAYS.ID.eq(claim.mediaId()))
            .and(REPLAYS.STATUS.eq(MediaStatus.PENDING.id()))
            .and(REPLAYS.VALIDATION_LEASE_EXPIRES_AT.isNull().or(REPLAYS.VALIDATION_LEASE_EXPIRES_AT.le(now)))
            .execute() == 1;
    }

    @Override
    public boolean holdClaim(MediaUploadClaim claim) {
        return dsl.update(REPLAYS)
            .set(REPLAYS.VALIDATION_LEASE_EXPIRES_AT, claim.leaseExpiresAt())
            .where(heldBy(claim))
            .execute() == 1;
    }

    @Override
    public boolean completeUpload(MediaUploadClaim claim, UploadedFile file, int formatVersion) {
        return dsl.update(REPLAYS)
            .set(REPLAYS.STATUS, MediaStatus.COMPLETE.id())
            .set(REPLAYS.STORAGE_KEY, TextLimits.require(REPLAYS.STORAGE_KEY, file.storageKey()))
            .set(REPLAYS.FILE_SIZE, file.size())
            .set(REPLAYS.FORMAT_VERSION, formatVersion)
            .setNull(REPLAYS.VALIDATION_LEASE_EXPIRES_AT)
            .where(heldBy(claim))
            .execute() == 1;
    }

    @Override
    public boolean failUpload(MediaUploadClaim claim) {
        return dsl.update(REPLAYS)
            .set(REPLAYS.STATUS, MediaStatus.FAILED.id())
            .setNull(REPLAYS.VALIDATION_LEASE_EXPIRES_AT)
            .where(heldBy(claim))
            .execute() == 1;
    }

    @Override
    public boolean releaseUpload(MediaUploadClaim claim) {
        return dsl.update(REPLAYS)
            .setNull(REPLAYS.VALIDATION_LEASE_EXPIRES_AT)
            .where(heldBy(claim))
            .execute() == 1;
    }

    private static Condition heldBy(MediaUploadClaim claim) {
        return REPLAYS.ID.eq(claim.mediaId())
            .and(REPLAYS.STATUS.eq(MediaStatus.PENDING.id()))
            .and(REPLAYS.VALIDATION_LEASE_EXPIRES_AT.eq(claim.leaseExpiresAt()));
    }

    @Override
    public Optional<ReplayDocument> findById(String replayId) {
        return dsl.selectFrom(REPLAYS)
            .where(REPLAYS.ID.eq(replayId))
            .fetchOptional()
            .map(this::toReplayWithLabels);
    }

    @Override
    public List<ReplayDocument> findByIds(Collection<String> replayIds) {
        List<String> matchable = replayIds.stream()
            .filter(id -> TextLimits.canMatch(REPLAYS.ID, id))
            .distinct()
            .sorted()
            .toList();
        return InClauseChunks.<String, ReplayDocument>collect(matchable, chunk -> dsl.select(COLUMNS_WITHOUT_LABELS)
            .from(REPLAYS)
            .where(REPLAYS.ID.in(chunk))
            .orderBy(REPLAYS.ID)
            .fetch()
            .map(JooqReplayRepository::toReplay));
    }

    @Override
    public boolean saveLabels(String replayId, List<ReplayLabel> labels) {
        if (!TextLimits.canMatch(REPLAYS.ID, replayId)) {
            return false;
        }
        return dsl.update(REPLAYS)
            .set(REPLAYS.LABELS_JSON, jsonColumns.write(labels))
            .where(REPLAYS.ID.eq(replayId))
            .execute() == 1;
    }

    @Override
    public List<ReplayDocument> findByTargetUuid(String targetUuid, int limit) {
        return dsl.select(COLUMNS_WITHOUT_LABELS)
            .from(REPLAYS)
            .where(REPLAYS.TARGET_UUID.eq(targetUuid))
            .orderBy(REPLAYS.CREATED_AT.desc(), REPLAYS.ID.desc())
            .limit(Math.min(limit, MAX_LISTED))
            .fetch()
            .map(JooqReplayRepository::toReplay);
    }

    @Override
    public List<ReplayDocument> findUnusable(Instant cutoff, @Nullable MediaCursor after, int limit) {
        Condition unleased = REPLAYS.VALIDATION_LEASE_EXPIRES_AT.isNull().or(REPLAYS.VALIDATION_LEASE_EXPIRES_AT.le(cutoff));
        return findPage(REPLAYS.STATUS.in(MediaStatus.PENDING.id(), MediaStatus.FAILED.id()).and(unleased), cutoff, after, limit);
    }

    @Override
    public List<ReplayDocument> findCompletedBefore(Instant cutoff, @Nullable MediaCursor after, int limit) {
        return findPage(REPLAYS.STATUS.eq(MediaStatus.COMPLETE.id()), cutoff, after, limit);
    }

    @Override
    public List<ReplayDocument> findByStorageKeys(Collection<String> storageKeys) {
        return InClauseChunks.<String, ReplayDocument>collect(storageKeys, chunk -> dsl.select(COLUMNS_WITHOUT_LABELS)
            .from(REPLAYS)
            .where(REPLAYS.STORAGE_KEY.in(chunk))
            .orderBy(REPLAYS.ID)
            .fetch()
            .map(JooqReplayRepository::toReplay));
    }

    @Override
    public List<ReplayDocument> lockForDeletion(Collection<String> replayIds) {
        UnitFrame.requireWrite();
        List<String> matchable = replayIds.stream()
            .filter(id -> TextLimits.canMatch(REPLAYS.ID, id))
            .distinct()
            .sorted()
            .toList();
        return InClauseChunks.<String, ReplayDocument>collect(matchable, chunk -> lockingOnExternal(dsl.select(COLUMNS_WITHOUT_LABELS)
            .from(REPLAYS)
            .where(REPLAYS.ID.in(chunk))
            .orderBy(REPLAYS.ID))
            .fetch()
            .map(JooqReplayRepository::toReplay));
    }

    private Select<Record> lockingOnExternal(SelectForUpdateStep<Record> query) {
        return dialect.isExternal() ? query.forUpdate() : query;
    }

    @Override
    public long deleteByIds(Collection<String> replayIds) {
        return InClauseChunks.<String>sum(replayIds.stream().sorted().toList(),
            chunk -> dsl.deleteFrom(REPLAYS).where(REPLAYS.ID.in(chunk)).execute());
    }

    private List<ReplayDocument> findPage(Condition which, Instant cutoff, @Nullable MediaCursor after, int limit) {
        Condition older = which.and(REPLAYS.CREATED_AT.lt(cutoff));
        return dsl.select(COLUMNS_WITHOUT_LABELS)
            .from(REPLAYS)
            .where(after == null ? older : older.and(Keyset.after(REPLAYS.CREATED_AT, after.createdAt(), REPLAYS.ID, after.id())))
            .orderBy(REPLAYS.CREATED_AT, REPLAYS.ID)
            .limit(Math.min(limit, MAX_PAGE))
            .fetch()
            .map(JooqReplayRepository::toReplay);
    }

    private ReplayDocument toReplayWithLabels(ReplaysRecord row) {
        ReplayDocument replay = toReplay(row);
        replay.setLabels(jsonColumns.read(row.getLabelsJson(), LABELS));
        return replay;
    }

    private static ReplayDocument toReplay(Record row) {
        ReplayDocument replay = new ReplayDocument();
        replay.setId(row.get(REPLAYS.ID));
        replay.setMcVersion(row.get(REPLAYS.MC_VERSION));
        replay.setTargetUuid(row.get(REPLAYS.TARGET_UUID));
        replay.setTargetName(row.get(REPLAYS.TARGET_NAME));
        replay.setFileSize(row.get(REPLAYS.FILE_SIZE));
        replay.setFormatVersion(row.get(REPLAYS.FORMAT_VERSION));
        replay.setStorageKey(row.get(REPLAYS.STORAGE_KEY));
        replay.setShareStorageKey(row.get(REPLAYS.SHARE_STORAGE_KEY));
        replay.setStatus(MediaStatus.fromId(row.get(REPLAYS.STATUS)).orElse(MediaStatus.FAILED));
        replay.setCreatedAt(row.get(REPLAYS.CREATED_AT));
        return replay;
    }
}
