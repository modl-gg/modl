package gg.modl.backend.storage.repository;

import static gg.modl.backend.database.jooq.Tables.HOMEPAGE_CARDS;
import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_ARTICLES;
import static gg.modl.backend.database.jooq.Tables.KNOWLEDGEBASE_CATEGORIES;
import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTES;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_FILES;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_TICKETS;
import static gg.modl.backend.database.jooq.Tables.SETTINGS;
import static gg.modl.backend.database.jooq.Tables.STORAGE_FILES;
import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_FILES;

import gg.modl.backend.database.ChildRows;
import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.Keyset;
import gg.modl.backend.punishment.repository.PunishmentConditions;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.StorageKeyMentions;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.TableField;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqAttachedFileRepository implements AttachedFileRepository {
    private static final List<String> CATEGORIES = Stream.of(MediaCategory.TICKET, MediaCategory.APPEAL, MediaCategory.EVIDENCE)
        .map(MediaCategory::uploadType)
        .toList();

    private static final List<TableField<?, String>> TEXTS_WITHOUT_AN_END = List.of(
        KNOWLEDGEBASE_ARTICLES.CONTENT, KNOWLEDGEBASE_CATEGORIES.DESCRIPTION, HOMEPAGE_CARDS.DESCRIPTION, HOMEPAGE_CARDS.ACTION_URL,
        SETTINGS.DATA_JSON, PLAYER_NOTES.BODY);

    private final DSLContext dsl;
    private final ChildRows childRows;

    @Override
    public List<AttachedFile> findStoredBetween(Instant since, Instant before, @Nullable AttachedFile after, int limit) {
        Condition stored = attached().and(STORAGE_FILES.CREATED_AT.ge(since)).and(STORAGE_FILES.CREATED_AT.lt(before));
        return dsl.select(STORAGE_FILES.CREATED_AT, STORAGE_FILES.STORAGE_KEY)
            .from(STORAGE_FILES)
            .where(after == null ? stored
                : stored.and(Keyset.after(STORAGE_FILES.CREATED_AT, after.createdAt(), STORAGE_FILES.STORAGE_KEY, after.key())))
            .orderBy(STORAGE_FILES.CREATED_AT, STORAGE_FILES.STORAGE_KEY)
            .limit(limit)
            .fetch(row -> new AttachedFile(row.value1(), row.value2()));
    }

    @Override
    public List<String> lockForDeletion(List<String> keys) {
        List<String> ordered = keys.stream().sorted().toList();
        childRows.lockRows(STORAGE_FILES, STORAGE_FILES.STORAGE_KEY, ordered);
        return InClauseChunks.<String, String>collect(ordered, chunk -> dsl.select(STORAGE_FILES.STORAGE_KEY)
            .from(STORAGE_FILES)
            .where(STORAGE_FILES.STORAGE_KEY.in(chunk))
            .and(attached())
            .orderBy(STORAGE_FILES.STORAGE_KEY)
            .fetch(STORAGE_FILES.STORAGE_KEY));
    }

    @Override
    public Set<String> findNeededSince(List<String> keys, Instant cutoff, Instant now) {
        Set<String> needed = new HashSet<>();
        for (List<String> chunk : InClauseChunks.<String>of(keys)) {
            needed.addAll(dsl.selectDistinct(TICKET_FILES.STORAGE_KEY)
                .from(TICKET_FILES)
                .join(TICKETS).on(TICKETS.ID.eq(TICKET_FILES.TICKET_ID))
                .where(TICKET_FILES.STORAGE_KEY.in(chunk))
                .and(DSL.or(
                    TICKET_FILES.ATTACHED_AT.ge(cutoff),
                    TICKETS.CLOSED_AT.isNull(),
                    TICKETS.CLOSED_AT.ge(cutoff),
                    DSL.exists(DSL.selectOne()
                        .from(PUNISHMENTS)
                        .where(PUNISHMENTS.ID.eq(TICKETS.APPEAL_PUNISHMENT_ID))
                        .and(PunishmentConditions.notEndedBefore(cutoff, now))),
                    DSL.exists(DSL.selectOne()
                        .from(PUNISHMENT_TICKETS)
                        .join(PUNISHMENTS).on(PUNISHMENTS.ID.eq(PUNISHMENT_TICKETS.PUNISHMENT_ID))
                        .where(PUNISHMENT_TICKETS.TICKET_ID.eq(TICKETS.ID))
                        .and(PunishmentConditions.notEndedBefore(cutoff, now)))))
                .fetch(TICKET_FILES.STORAGE_KEY));
            needed.addAll(dsl.selectDistinct(PUNISHMENT_FILES.STORAGE_KEY)
                .from(PUNISHMENT_FILES)
                .join(PUNISHMENTS).on(PUNISHMENTS.ID.eq(PUNISHMENT_FILES.PUNISHMENT_ID))
                .where(PUNISHMENT_FILES.STORAGE_KEY.in(chunk))
                .and(PUNISHMENT_FILES.ATTACHED_AT.ge(cutoff).or(PunishmentConditions.notEndedBefore(cutoff, now)))
                .fetch(PUNISHMENT_FILES.STORAGE_KEY));
        }
        return needed;
    }

    @Override
    public Set<String> findKeptForever() {
        Set<String> kept = new HashSet<>();
        for (TableField<?, String> text : TEXTS_WITHOUT_AN_END) {
            kept.addAll(StorageKeyMentions.in(dsl.select(text)
                .from(text.getTable())
                .where(StorageKeyQueries.mentionsAnyKey(List.of(text)))
                .fetch(text)
                .stream()));
        }
        return kept;
    }

    @Override
    public void lockMentioned(String text) {
        FileReferences.lockMentioned(childRows, text);
    }

    private static Condition attached() {
        return STORAGE_FILES.CATEGORY.in(CATEGORIES).and(STORAGE_FILES.UNATTACHED_EXPIRES_AT.isNull());
    }
}
