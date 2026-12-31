package gg.modl.backend.storage.repository;

import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_EVIDENCE;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_MODIFICATIONS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_NOTES;
import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_NOTES;
import static gg.modl.backend.database.jooq.Tables.TICKET_REPLIES;

import gg.modl.backend.database.Keyset;
import gg.modl.backend.database.Upserts;
import gg.modl.backend.storage.StorageKeyMentions;
import gg.modl.backend.storage.repository.FileReferences.Reference;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Result;
import org.jooq.TableField;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

public final class FileReferenceBackfill {
    private static final int PAGE_SIZE = 500;
    private static final Field<Integer> ONLY_ROW = DSL.inline(0);
    private static final List<Source> TICKET_TEXTS = List.of(
        new Source(TICKETS.ID, ONLY_ROW, TICKETS.CREATED_AT, List.of(TICKETS.SUBJECT, TICKETS.FORM_DATA_JSON, TICKETS.DATA_JSON)),
        new Source(TICKET_REPLIES.TICKET_ID, TICKET_REPLIES.SEQ, TICKET_REPLIES.CREATED_AT,
            List.of(TICKET_REPLIES.CONTENT, TICKET_REPLIES.ATTACHMENTS_JSON)),
        new Source(TICKET_NOTES.TICKET_ID, TICKET_NOTES.SEQ, TICKET_NOTES.CREATED_AT,
            List.of(TICKET_NOTES.BODY, TICKET_NOTES.ATTACHMENTS_JSON)));
    private static final List<Source> PUNISHMENT_TEXTS = List.of(
        new Source(PUNISHMENTS.ID, ONLY_ROW, PUNISHMENTS.ISSUED_AT, List.of(PUNISHMENTS.REASON)),
        new Source(PUNISHMENT_MODIFICATIONS.PUNISHMENT_ID, PUNISHMENT_MODIFICATIONS.SEQ, PUNISHMENT_MODIFICATIONS.CREATED_AT,
            List.of(PUNISHMENT_MODIFICATIONS.REASON)),
        new Source(PUNISHMENT_NOTES.PUNISHMENT_ID, PUNISHMENT_NOTES.SEQ, PUNISHMENT_NOTES.CREATED_AT, List.of(PUNISHMENT_NOTES.BODY)),
        new Source(PUNISHMENT_EVIDENCE.PUNISHMENT_ID, PUNISHMENT_EVIDENCE.SEQ, PUNISHMENT_EVIDENCE.UPLOADED_AT,
            List.of(PUNISHMENT_EVIDENCE.URL, PUNISHMENT_EVIDENCE.BODY)));

    private FileReferenceBackfill() {
    }

    public static void run(DSLContext dsl, Upserts upserts) {
        FileReferences<?> tickets = FileReferences.ofTickets(dsl, upserts);
        TICKET_TEXTS.forEach(source -> source.copyInto(tickets, dsl));
        FileReferences<?> punishments = FileReferences.ofPunishments(dsl, upserts);
        PUNISHMENT_TEXTS.forEach(source -> source.copyInto(punishments, dsl));
    }

    private record Source(TableField<?, String> owner, Field<Integer> seq, TableField<?, Instant> writtenAt,
                          List<TableField<?, String>> texts) {
        void copyInto(FileReferences<?> references, DSLContext dsl) {
            Record last = null;
            do {
                Result<Record> page = pageAfter(last, dsl);
                Map<Reference, Instant> found = new HashMap<>();
                page.forEach(row -> StorageKeyMentions.in(texts.stream().map(row::get)).forEach(key ->
                    found.merge(new Reference(row.get(owner), key), row.get(writtenAt), Source::later)));
                references.store(found);
                last = page.size() < PAGE_SIZE ? null : page.getLast();
            } while (last != null);
        }

        private Result<Record> pageAfter(@Nullable Record last, DSLContext dsl) {
            Condition mentioning = StorageKeyQueries.mentionsAnyKey(texts);
            return dsl.select(Stream.concat(Stream.of(owner, seq, writtenAt), texts.stream()).toList())
                .from(owner.getTable())
                .where(last == null ? mentioning : mentioning.and(Keyset.after(owner, last.get(owner), seq, last.get(seq))))
                .orderBy(seq == ONLY_ROW ? List.of(owner) : List.of(owner, seq))
                .limit(PAGE_SIZE)
                .fetch();
        }

        private static Instant later(Instant one, Instant other) {
            return one.isAfter(other) ? one : other;
        }
    }
}
