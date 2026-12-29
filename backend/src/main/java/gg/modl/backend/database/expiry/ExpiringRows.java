package gg.modl.backend.database.expiry;

import gg.modl.backend.database.PrimaryKeys;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.jooq.Condition;
import org.jooq.Field;
import org.jooq.Table;

public record ExpiringRows(Table<?> table, Field<Instant> timestamp, UnaryOperator<Instant> expiredBefore) {
    public ExpiringRows {
        PrimaryKeys.of(table);
    }

    public ExpiringRows(Table<?> table, Field<Instant> expiresAt) {
        this(table, expiresAt, UnaryOperator.identity());
    }

    public static ExpiringRows keptFor(Table<?> table, Field<Instant> createdAt, Supplier<Duration> lifetime) {
        return new ExpiringRows(table, createdAt, now -> now.minus(lifetime.get()));
    }

    public Condition expiredAt(Instant now) {
        return timestamp.lt(expiredBefore.apply(now));
    }

    public Condition keptAt(Instant now) {
        return timestamp.ge(expiredBefore.apply(now));
    }

    public List<Field<?>> key() {
        return PrimaryKeys.fieldsOf(table);
    }
}
