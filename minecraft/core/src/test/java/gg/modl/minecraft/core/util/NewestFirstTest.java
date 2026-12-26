package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NewestFirstTest {
    @Test
    void theNewestEntryComesFirstAndEntriesWithoutADateComeLast() {
        List<Entry> entries = Arrays.asList(new Entry("undated", null), new Entry("old", 1L), new Entry("new", 3L),
                new Entry("also undated", null), new Entry("middle", 2L));

        assertEquals("new, middle, old, undated, also undated", names(NewestFirst.of(entries, entry -> entry.date)));
        assertEquals("undated, old, new, also undated, middle", names(entries));
    }

    @Test
    void entriesOfTheSameMomentKeepTheirOrder() {
        List<Entry> entries = Arrays.asList(new Entry("first", 5L), new Entry("second", 5L), new Entry("third", 5L));

        assertEquals("first, second, third", names(NewestFirst.of(entries, entry -> entry.date)));
    }

    private static String names(List<Entry> entries) {
        StringBuilder names = new StringBuilder();
        for (Entry entry : entries) names.append(names.length() == 0 ? "" : ", ").append(entry.name);
        return names.toString();
    }

    private static final class Entry {
        private final String name;
        private final Instant date;

        private Entry(String name, Long millis) {
            this.name = name;
            this.date = millis == null ? null : Instant.ofEpochMilli(millis);
        }
    }
}
