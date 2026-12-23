package gg.modl.backend.media.share;

import static gg.modl.backend.database.jooq.Tables.MEDIA_SHARES;
import static gg.modl.backend.database.jooq.Tables.REPLAYS;
import static gg.modl.backend.database.jooq.Tables.VOICE_CLIPS;

import gg.modl.backend.database.ChildRows;
import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.jooq.tables.records.MediaSharesRecord;
import gg.modl.backend.media.MediaKind;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record2;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqMediaShareRepository implements MediaShareRepository {
    private final DSLContext dsl;
    private final ChildRows childRows;

    @Override
    public InsertedShare insertWithinLimit(MediaShare share, int openLimit, int closedKept, Instant now) {
        lockParent(share.kind(), share.mediaId());
        Condition ofMedia = ofMedia(share.kind(), share.mediaId());
        Condition open = openAt(now);
        if (dsl.fetchCount(MEDIA_SHARES, ofMedia.and(open)) >= openLimit) {
            return InsertedShare.refused();
        }
        insert(share);
        List<Record2<String, String>> pruned = dsl.select(MEDIA_SHARES.ID, MEDIA_SHARES.DERIVED_STORAGE_KEY).from(MEDIA_SHARES)
            .where(ofMedia.andNot(open))
            .orderBy(MEDIA_SHARES.CREATED_AT.desc(), MEDIA_SHARES.ID.desc())
            .offset(closedKept)
            .fetch();
        List<String> prunedIds = pruned.stream().map(Record2::value1).toList();
        InClauseChunks.sum(prunedIds, chunk -> dsl.deleteFrom(MEDIA_SHARES).where(MEDIA_SHARES.ID.in(chunk)).execute());
        return new InsertedShare(true, pruned.stream().map(Record2::value2).filter(Objects::nonNull).toList());
    }

    private void lockParent(MediaKind kind, String mediaId) {
        switch (kind) {
            case REPLAY -> childRows.lockRow(REPLAYS, REPLAYS.ID, TextLimits.require(REPLAYS.ID, mediaId));
            case VOICE -> childRows.lockRow(VOICE_CLIPS, VOICE_CLIPS.ID, TextLimits.require(VOICE_CLIPS.ID, mediaId));
        }
    }

    private void insert(MediaShare share) {
        MediaSharesRecord row = new MediaSharesRecord();
        row.setId(TextLimits.require(MEDIA_SHARES.ID, share.id()));
        row.setKind(TextLimits.require(MEDIA_SHARES.KIND, share.kind().id()));
        row.setMediaId(TextLimits.require(MEDIA_SHARES.MEDIA_ID, share.mediaId()));
        row.setTokenHash(TextLimits.require(MEDIA_SHARES.TOKEN_HASH, share.tokenHash()));
        row.setCreatedBy(TextLimits.require(MEDIA_SHARES.CREATED_BY, share.createdBy()));
        row.setCreatedAt(share.createdAt());
        row.setExpiresAt(share.expiresAt());
        row.setRevokedAt(share.revokedAt());
        row.setViewCount(share.viewCount());
        row.setLastViewedAt(share.lastViewedAt());
        row.setDerivedStorageKey(TextLimits.requireIfPresent(MEDIA_SHARES.DERIVED_STORAGE_KEY, share.derivedStorageKey()));
        row.setDerivedSha256(TextLimits.requireIfPresent(MEDIA_SHARES.DERIVED_SHA256, share.derivedSha256()));
        dsl.insertInto(MEDIA_SHARES).set(row).execute();
    }

    @Override
    public List<MediaShare> listFor(MediaKind kind, String mediaId) {
        if (!TextLimits.canMatch(MEDIA_SHARES.MEDIA_ID, mediaId)) {
            return List.of();
        }
        return dsl.selectFrom(MEDIA_SHARES)
            .where(ofMedia(kind, mediaId))
            .orderBy(MEDIA_SHARES.CREATED_AT.desc(), MEDIA_SHARES.ID.desc())
            .fetch(JooqMediaShareRepository::toShare);
    }

    @Override
    public Optional<MediaShare> findFor(MediaKind kind, String mediaId, String shareId) {
        if (!TextLimits.canMatch(MEDIA_SHARES.MEDIA_ID, mediaId) || !TextLimits.canMatch(MEDIA_SHARES.ID, shareId)) {
            return Optional.empty();
        }
        return dsl.selectFrom(MEDIA_SHARES)
            .where(MEDIA_SHARES.ID.eq(shareId))
            .and(ofMedia(kind, mediaId))
            .fetchOptional()
            .map(JooqMediaShareRepository::toShare);
    }

    @Override
    public Optional<MediaShare> findByTokenHash(String tokenHash) {
        if (!TextLimits.canMatch(MEDIA_SHARES.TOKEN_HASH, tokenHash)) {
            return Optional.empty();
        }
        return dsl.selectFrom(MEDIA_SHARES)
            .where(MEDIA_SHARES.TOKEN_HASH.eq(tokenHash))
            .fetchOptional()
            .map(JooqMediaShareRepository::toShare);
    }

    @Override
    public boolean revoke(String shareId, Instant revokedAt) {
        return dsl.update(MEDIA_SHARES)
            .set(MEDIA_SHARES.REVOKED_AT, revokedAt)
            .where(MEDIA_SHARES.ID.eq(shareId))
            .and(MEDIA_SHARES.REVOKED_AT.isNull())
            .execute() == 1;
    }

    @Override
    public void addViews(String shareId, long views, Instant lastViewedAt) {
        dsl.update(MEDIA_SHARES)
            .set(MEDIA_SHARES.VIEW_COUNT, MEDIA_SHARES.VIEW_COUNT.plus(views))
            .set(MEDIA_SHARES.LAST_VIEWED_AT, lastViewedAt)
            .where(MEDIA_SHARES.ID.eq(shareId))
            .execute();
    }

    @Override
    public Set<String> findMediaIdsWithOpenShare(MediaKind kind, Collection<String> mediaIds, Instant now) {
        return Set.copyOf(InClauseChunks.<String, String>collect(matchable(mediaIds), chunk -> dsl.selectDistinct(MEDIA_SHARES.MEDIA_ID)
            .from(MEDIA_SHARES)
            .where(MEDIA_SHARES.KIND.eq(kind.id()))
            .and(MEDIA_SHARES.MEDIA_ID.in(chunk))
            .and(openAt(now))
            .fetch(MEDIA_SHARES.MEDIA_ID)));
    }

    @Override
    public List<String> deleteFor(MediaKind kind, Collection<String> mediaIds) {
        List<String> ids = matchable(mediaIds);
        List<String> derived = InClauseChunks.<String, String>collect(ids, chunk -> dsl.select(MEDIA_SHARES.DERIVED_STORAGE_KEY)
                .from(MEDIA_SHARES)
                .where(MEDIA_SHARES.KIND.eq(kind.id()))
                .and(MEDIA_SHARES.MEDIA_ID.in(chunk))
                .and(MEDIA_SHARES.DERIVED_STORAGE_KEY.isNotNull())
                .fetch(MEDIA_SHARES.DERIVED_STORAGE_KEY))
            .stream().filter(Objects::nonNull).toList();
        InClauseChunks.<String>sum(ids, chunk -> dsl.deleteFrom(MEDIA_SHARES)
            .where(MEDIA_SHARES.KIND.eq(kind.id()))
            .and(MEDIA_SHARES.MEDIA_ID.in(chunk))
            .execute());
        return derived;
    }

    private static List<String> matchable(Collection<String> mediaIds) {
        return mediaIds.stream().filter(id -> TextLimits.canMatch(MEDIA_SHARES.MEDIA_ID, id)).distinct().sorted().toList();
    }

    private static Condition ofMedia(MediaKind kind, String mediaId) {
        return MEDIA_SHARES.KIND.eq(kind.id()).and(MEDIA_SHARES.MEDIA_ID.eq(mediaId));
    }

    private static Condition openAt(Instant now) {
        return MEDIA_SHARES.REVOKED_AT.isNull()
            .and(MEDIA_SHARES.EXPIRES_AT.isNull().or(MEDIA_SHARES.EXPIRES_AT.gt(now)));
    }

    private static MediaShare toShare(MediaSharesRecord row) {
        return new MediaShare(row.getId(), MediaKind.fromId(row.getKind()).orElseThrow(), row.getMediaId(), row.getTokenHash(),
            row.getCreatedBy(), row.getCreatedAt(), row.getExpiresAt(), row.getRevokedAt(),
            row.getViewCount() == null ? 0L : row.getViewCount(), row.getLastViewedAt(), row.getDerivedStorageKey(),
            row.getDerivedSha256());
    }
}
