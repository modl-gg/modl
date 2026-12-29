package gg.modl.backend.database;

import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.unit.UnitFrame;
import java.util.Collection;
import java.util.List;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.TableField;
import org.jooq.impl.DSL;

public final class ChildRows {
    private final DSLContext dsl;
    private final DatabaseDialect dialect;
    private final InsertIfAbsent insertIfAbsent;

    public ChildRows(DSLContext dsl, DatabaseDialect dialect, InsertIfAbsent insertIfAbsent) {
        this.dsl = dsl;
        this.dialect = dialect;
        this.insertIfAbsent = insertIfAbsent;
    }

    public <R extends Record> int append(Runnable lockParent, Table<R> table, TableField<R, String> parentKey,
                                         TableField<R, Integer> seq, R row) {
        UnitFrame.requireWrite();
        lockParent.run();
        Integer next = dsl.select(DSL.coalesce(DSL.max(seq), 0).plus(1))
            .from(table)
            .where(parentKey.eq(row.get(parentKey)))
            .fetchSingle()
            .value1();
        row.set(seq, next);
        if (!insertIfAbsent.onPrimaryKey(table).insert(row)) {
            throw new ConcurrentUpdateException("Another append to " + table.getName() + " took sequence " + next);
        }
        return next;
    }

    public void lockRow(Table<?> table, Field<String> key, String value) {
        lockRows(table, key, List.of(value));
    }

    public void lockRows(Table<?> table, Field<String> key, Collection<String> values) {
        UnitFrame.requireWrite();
        if (dialect.isExternal()) {
            for (List<String> chunk : InClauseChunks.<String>of(values)) {
                dsl.selectOne().from(table).where(key.in(chunk)).orderBy(key).forUpdate().fetch();
            }
        }
    }
}
