package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.NamedColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TicketStatusLabelTest {
    private final LocaleManager locale = new LocaleManager();

    @ParameterizedTest
    @CsvSource({
            "open, menus.common.report_status_open",
            "Open, menus.common.report_status_open",
            "CLOSED, menus.common.report_status_closed",
            "closed, menus.common.report_status_closed",
            "Unfinished, menus.common.report_status_unfinished"
    })
    void aKnownStatusUsesItsLocalizedLabel(String status, String key) {
        assertEquals(locale.text(key).legacyText(), TicketStatusLabel.of(locale, status).legacyText());
    }

    @Test
    void aMissingStatusShowsTheUnknownWordInGray() {
        assertEquals(NamedColor.GRAY.legacy() + locale.unknownWord().legacyText(), TicketStatusLabel.of(locale, null).legacyText());
    }

    @Test
    void anUnrecognizedStatusShowsTheUnknownWordInGray() {
        assertEquals(NamedColor.GRAY.legacy() + locale.unknownWord().legacyText(), TicketStatusLabel.of(locale, "escalated").legacyText());
    }

    @Test
    void theStatusesHaveDistinctLabels() {
        String open = TicketStatusLabel.of(locale, "open").legacyText();
        String closed = TicketStatusLabel.of(locale, "closed").legacyText();
        String unfinished = TicketStatusLabel.of(locale, "unfinished").legacyText();

        assertEquals(3, new HashSet<>(Arrays.asList(open, closed, unfinished)).size());
    }
}
