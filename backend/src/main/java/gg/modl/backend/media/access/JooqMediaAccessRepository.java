package gg.modl.backend.media.access;

import static gg.modl.backend.database.jooq.Tables.MEDIA_ACCESS;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.Keyset;
import gg.modl.backend.database.jooq.tables.records.MediaAccessRecord;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.media.MediaKind;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqMediaAccessRepository implements MediaAccessRepository {
    private final DSLContext dsl;

    @Override
    public void insert(MediaAccessEntry entry) {
        MediaAccessRecord row = new MediaAccessRecord();
        row.setId(TextLimits.require(MEDIA_ACCESS.ID, entry.id()));
        row.setStaffId(TextLimits.require(MEDIA_ACCESS.STAFF_ID, entry.staffId()));
        row.setStaffName(TextLimits.require(MEDIA_ACCESS.STAFF_NAME, entry.staffName()));
        row.setMediaKind(TextLimits.require(MEDIA_ACCESS.MEDIA_KIND, entry.kind().id()));
        row.setMediaId(TextLimits.require(MEDIA_ACCESS.MEDIA_ID, entry.mediaId()));
        row.setAccessKind(entry.access().name());
        row.setAccessedAt(entry.accessedAt());
        dsl.insertInto(MEDIA_ACCESS).set(row).execute();
    }

    @Override
    public List<MediaAccessEntry> list(MediaKind kind, String mediaId, @Nullable MediaAccessCursor before, int limit) {
        if (!TextLimits.canMatch(MEDIA_ACCESS.MEDIA_ID, mediaId)) {
            return List.of();
        }
        Condition condition = MEDIA_ACCESS.MEDIA_KIND.eq(kind.id()).and(MEDIA_ACCESS.MEDIA_ID.eq(mediaId));
        if (before != null) {
            condition = condition.and(Keyset.before(MEDIA_ACCESS.ACCESSED_AT, before.accessedAt(), MEDIA_ACCESS.ID, before.id()));
        }
        return dsl.selectFrom(MEDIA_ACCESS)
            .where(condition)
            .orderBy(MEDIA_ACCESS.ACCESSED_AT.desc(), MEDIA_ACCESS.ID.desc())
            .limit(limit)
            .fetch(row -> new MediaAccessEntry(row.getId(), row.getStaffId(), row.getStaffName(),
                MediaKind.fromId(row.getMediaKind()).orElseThrow(), row.getMediaId(), MediaAccessKind.valueOf(row.getAccessKind()),
                row.getAccessedAt()));
    }

    @Override
    public long deleteOlderThan(Instant cutoff, int limit) {
        List<String> ids = dsl.select(MEDIA_ACCESS.ID).from(MEDIA_ACCESS)
            .where(MEDIA_ACCESS.ACCESSED_AT.lt(cutoff))
            .orderBy(MEDIA_ACCESS.ACCESSED_AT, MEDIA_ACCESS.ID)
            .limit(limit)
            .fetch(MEDIA_ACCESS.ID);
        return InClauseChunks.<String>sum(ids, chunk -> dsl.deleteFrom(MEDIA_ACCESS).where(MEDIA_ACCESS.ID.in(chunk)).execute());
    }
}
