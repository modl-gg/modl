package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.locale.LocaleManager;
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
        assertEquals(locale.getMessage(key), TicketStatusLabel.of(locale, status));
    }

    @Test
    void aMissingStatusShowsTheUnknownWordInGray() {
        assertEquals(MenuItems.COLOR_GRAY + locale.getUnknownWord(), TicketStatusLabel.of(locale, null));
    }

    @Test
    void anUnrecognizedStatusShowsTheUnknownWordInGray() {
        assertEquals(MenuItems.COLOR_GRAY + locale.getUnknownWord(), TicketStatusLabel.of(locale, "escalated"));
    }

    @Test
    void theStatusesHaveDistinctLabels() {
        String open = TicketStatusLabel.of(locale, "open");
        String closed = TicketStatusLabel.of(locale, "closed");
        String unfinished = TicketStatusLabel.of(locale, "unfinished");

        assertEquals(3, new HashSet<>(Arrays.asList(open, closed, unfinished)).size());
    }
}
