package gg.modl.backend.database;

import gg.modl.backend.database.jooq.DefaultSchema;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Table;
import org.jooq.impl.DSL;

public final class Sequencer {
    private static final int MILLIS_SHIFT = 20;

    private final Clock clock;
    private final AtomicLong last;

    Sequencer(Clock clock, long last) {
        this.clock = clock;
        this.last = new AtomicLong(last);
    }

    public static Sequencer seed(DSLContext dsl, Clock clock) {
        long highestId = sequencedTables().stream()
            .flatMap(table -> highestId(dsl, table).stream())
            .mapToLong(Long::longValue)
            .max()
            .orElse(0L);
        return new Sequencer(clock, Math.max(floorAt(clock.instant()), highestId + 1));
    }

    static List<Table<?>> sequencedTables() {
        return DefaultSchema.DEFAULT_SCHEMA.getTables().stream()
            .filter(Sequencer::hasSequencedId)
            .toList();
    }

    private static boolean hasSequencedId(Table<?> table) {
        List<Field<?>> primaryKey = PrimaryKeys.fieldsOf(table);
        return primaryKey.size() == 1 && primaryKey.getFirst().getType() == Long.class;
    }

    private static Optional<Long> highestId(DSLContext dsl, Table<?> table) {
        return dsl.select(DSL.max(PrimaryKeys.fieldsOf(table).getFirst().coerce(Long.class))).from(table)
            .fetchOptional(0, Long.class);
    }

    public long next() {
        long floor = floorAt(clock.instant());
        return last.updateAndGet(previous -> Math.max(previous + 1, floor));
    }

    public static long floorAt(Instant instant) {
        return instant.toEpochMilli() << MILLIS_SHIFT;
    }
}
