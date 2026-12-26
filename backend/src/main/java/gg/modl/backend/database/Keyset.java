package gg.modl.backend.database;

import org.jooq.Condition;
import org.jooq.Field;

public final class Keyset {
    private Keyset() {
    }

    public static <A, B> Condition after(Field<A> first, A firstValue, Field<B> second, B secondValue) {
        return first.ge(firstValue).and(first.gt(firstValue).or(second.gt(secondValue)));
    }

    public static <A, B> Condition before(Field<A> first, A firstValue, Field<B> second, B secondValue) {
        return first.le(firstValue).and(first.lt(firstValue).or(second.lt(secondValue)));
    }
}
