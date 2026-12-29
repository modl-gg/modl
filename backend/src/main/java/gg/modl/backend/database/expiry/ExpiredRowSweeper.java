package gg.modl.backend.database.expiry;

import gg.modl.backend.database.unit.UnitOfWork;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.OrderField;
import org.jooq.Record;
import org.jooq.RowN;
import org.jooq.impl.DSL;

@Slf4j
public final class ExpiredRowSweeper {
    public static final int BATCH_SIZE = 500;

    private final List<ExpiringRows> expiringRows;
    private final UnitOfWork unitOfWork;
    private final DSLContext dsl;
    private final Clock clock;

    public ExpiredRowSweeper(List<ExpiringRows> expiringRows, UnitOfWork unitOfWork, DSLContext dsl, Clock clock) {
        this.expiringRows = List.copyOf(expiringRows);
        this.unitOfWork = unitOfWork;
        this.dsl = dsl;
        this.clock = clock;
    }

    public long sweep() {
        Instant now = clock.instant();
        long deleted = 0;
        for (ExpiringRows rows : expiringRows) {
            deleted += sweep(rows, now);
        }
        if (deleted > 0) {
            log.debug("Deleted {} expired rows", deleted);
        }
        return deleted;
    }

    private long sweep(ExpiringRows rows, Instant now) {
        Condition expired = rows.expiredAt(now);
        if (!hasExpired(rows, expired)) {
            return 0;
        }
        long deleted = 0;
        int batch;
        do {
            batch = unitOfWork.write(() -> deleteBatch(rows, expired));
            deleted += batch;
        } while (batch == BATCH_SIZE);
        return deleted;
    }

    private boolean hasExpired(ExpiringRows rows, Condition expired) {
        return unitOfWork.read(() -> dsl.fetchExists(rows.table(), expired));
    }

    private int deleteBatch(ExpiringRows rows, Condition expired) {
        List<Field<?>> key = rows.key();
        List<RowN> keys = dsl.select(key)
            .from(rows.table())
            .where(expired)
            .orderBy(oldestFirst(rows.timestamp(), key))
            .limit(BATCH_SIZE)
            .fetch()
            .map(ExpiredRowSweeper::keyRow);
        if (keys.isEmpty()) {
            return 0;
        }
        dsl.deleteFrom(rows.table())
            .where(DSL.row(key).in(keys))
            .and(expired)
            .execute();
        return keys.size();
    }

    private static List<OrderField<?>> oldestFirst(Field<Instant> timestamp, List<Field<?>> key) {
        return Stream.<OrderField<?>>concat(Stream.of(timestamp), key.stream()).toList();
    }

    private static RowN keyRow(Record key) {
        return DSL.row(key.intoArray());
    }
}
