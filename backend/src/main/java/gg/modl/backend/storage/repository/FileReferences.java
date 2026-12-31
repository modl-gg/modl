package gg.modl.backend.storage.repository;

import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_FILES;
import static gg.modl.backend.database.jooq.Tables.STORAGE_FILES;
import static gg.modl.backend.database.jooq.Tables.TICKET_FILES;

import gg.modl.backend.database.ChildRows;
import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.Upserts;
import gg.modl.backend.storage.StorageKeyMentions;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.TableField;

public final class FileReferences<R extends Record> {
    private final DSLContext dsl;
    private final Upserts upserts;
    private final Table<R> table;
    private final TableField<R, String> owner;
    private final TableField<R, String> storageKey;
    private final TableField<R, Instant> attachedAt;

    private FileReferences(DSLContext dsl, Upserts upserts, Table<R> table, TableField<R, String> owner, TableField<R, String> storageKey,
                           TableField<R, Instant> attachedAt) {
        this.dsl = dsl;
        this.upserts = upserts;
        this.table = table;
        this.owner = owner;
        this.storageKey = storageKey;
        this.attachedAt = attachedAt;
    }

    public static FileReferences<?> ofTickets(DSLContext dsl, Upserts upserts) {
        return new FileReferences<>(dsl, upserts, TICKET_FILES, TICKET_FILES.TICKET_ID, TICKET_FILES.STORAGE_KEY, TICKET_FILES.ATTACHED_AT);
    }

    public static FileReferences<?> ofPunishments(DSLContext dsl, Upserts upserts) {
        return new FileReferences<>(dsl, upserts, PUNISHMENT_FILES, PUNISHMENT_FILES.PUNISHMENT_ID, PUNISHMENT_FILES.STORAGE_KEY,
            PUNISHMENT_FILES.ATTACHED_AT);
    }

    public static void lockMentioned(ChildRows childRows, String text) {
        lock(childRows, StorageKeyMentions.in(Stream.of(text)));
    }

    public void record(ChildRows childRows, String ownerId, Instant now, Set<String> mentionedKeys) {
        Map<Reference, Instant> references = new LinkedHashMap<>();
        lock(childRows, mentionedKeys).forEach(key -> references.put(new Reference(ownerId, key), now));
        store(references);
    }

    void store(Map<Reference, Instant> references) {
        Set<String> stored = storedAmong(references.keySet().stream().map(Reference::storageKey).distinct().sorted().toList());
        List<R> rows = references.entrySet().stream()
            .filter(reference -> stored.contains(reference.getKey().storageKey()))
            .map(reference -> row(reference.getKey(), reference.getValue()))
            .toList();
        upserts.keepLatestOnPrimaryKey(table, rows, attachedAt);
    }

    private R row(Reference reference, Instant at) {
        R row = dsl.newRecord(table);
        row.set(owner, reference.ownerId());
        row.set(storageKey, reference.storageKey());
        row.set(attachedAt, at);
        return row;
    }

    private Set<String> storedAmong(List<String> keys) {
        return new HashSet<>(InClauseChunks.<String, String>collect(keys, chunk -> dsl.select(STORAGE_FILES.STORAGE_KEY)
            .from(STORAGE_FILES)
            .where(STORAGE_FILES.STORAGE_KEY.in(chunk))
            .fetch(STORAGE_FILES.STORAGE_KEY)));
    }

    private static List<String> lock(ChildRows childRows, Collection<String> mentionedKeys) {
        List<String> keys = StorageKeyQueries.storableKeys(STORAGE_FILES.STORAGE_KEY, mentionedKeys);
        childRows.lockRows(STORAGE_FILES, STORAGE_FILES.STORAGE_KEY, keys);
        return keys;
    }

    record Reference(String ownerId, String storageKey) {
    }
}
