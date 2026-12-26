package gg.modl.minecraft.core.util;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

public final class NewestFirst {
    private static final Comparator<@Nullable Instant> BY_DATE = Comparator.nullsLast(Comparator.<Instant>reverseOrder());

    private NewestFirst() {
    }

    public static <T> List<T> of(Collection<? extends T> entries, Function<? super T, @Nullable Instant> date) {
        List<T> sorted = new ArrayList<>(entries);
        sorted.sort((first, second) -> BY_DATE.compare(date.apply(first), date.apply(second)));
        return sorted;
    }
}
