package gg.modl.backend.ticket.repository;

import static gg.modl.backend.database.jooq.Tables.STAFF;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.text.ColumnLookups;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jooq.DSLContext;
import org.jspecify.annotations.Nullable;

record StaffNames(Map<String, String> byId) {
    static final StaffNames NONE = new StaffNames(Map.of());

    static StaffNames read(DSLContext dsl, Stream<@Nullable String> staffIds) {
        List<String> ids = staffIds.filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return NONE;
        }
        Map<String, String> names = new HashMap<>();
        InClauseChunks.collect(ColumnLookups.matchable(STAFF.ID, ids),
                chunk -> dsl.select(STAFF.ID, STAFF.USERNAME).from(STAFF).where(STAFF.ID.in(chunk)).fetch())
            .forEach(row -> names.put(row.value1(), row.value2()));
        return new StaffNames(names);
    }

    @Nullable String current(@Nullable String staffId, @Nullable String storedName) {
        return staffId == null ? storedName : byId.getOrDefault(staffId, storedName);
    }
}
