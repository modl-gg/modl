package gg.modl.minecraft.features.staffmode;

import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SidebarEntriesTest {
    private static final String LONG_LINE = "ABCDEFGHIJABCDEFGHIJABCDEFGHIJABCDEFGHIJABCDEFGHIJ";

    @Test
    void aLongLineIsCutToTheEntryLimit() {
        List<String> entries = SidebarEntries.of(Arrays.asList(line(LONG_LINE, 1)));

        assertEquals(LONG_LINE.substring(0, SidebarEntries.MAX_LENGTH), entries.get(0));
    }

    @Test
    void identicalLinesGetDistinctEntries() {
        List<String> entries = SidebarEntries.of(Arrays.asList(line(LONG_LINE, 2), line(LONG_LINE, 1)));

        assertEquals(2, entries.size());
        assertNotEquals(entries.get(0), entries.get(1));
        entries.forEach(entry -> assertTrue(entry.length() <= SidebarEntries.MAX_LENGTH));
    }

    private static ScoreboardContent.Line line(String text, int score) {
        return new ScoreboardContent.Line(ChatText.literal(text), score);
    }
}
