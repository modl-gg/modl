package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.support.LegacyLines;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestAccounts;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReportRenderUtilTest {
    private static final List<String> LOCALES = Arrays.asList("de_DE", "en_US", "es_ES", "fr_FR", "hi_IN", "it_IT",
            "ja_JP", "nl_NL", "pt_BR", "ru_RU", "zh_CN");
    private static final List<String> CONTENT_LORE_KEYS = Arrays.asList("menus.report_item.lore",
            "menus.staff_report_item.lore", "menus.linked_ticket_item.lore",
            "menus.link_report_item_unselected.lore", "menus.link_report_item_selected.lore");

    @Test
    void getPlayerNameToleratesMissingUsernameDates() {
        Account account = TestAccounts.account(
                UUID.fromString("123e4567-e89b-12d3-a456-426614174000"),
                Arrays.asList(TestAccounts.username("oldername"), TestAccounts.username("modltarget")));

        assertEquals("modltarget", ReportRenderUtil.getPlayerName(account));
    }

    @Test
    void aReportWithoutContentShowsItsSubject() {
        assertEquals("Chat Report", ReportRenderUtil.getReportContent(report("Chat Report", "")));
        assertEquals("Chat Report", ReportRenderUtil.getReportContent(report("Chat Report", null)));
        assertEquals("spamming", ReportRenderUtil.getReportContent(report("Chat Report", "spamming")));
    }

    @Test
    void reportTypesAreNamedThroughTheLocale() {
        MapLocaleManager locale = new MapLocaleManager()
                .put("menus.common.report_filters.gameplay", "Spielverhalten")
                .put("menus.common.report_filters.chat", "Chat-Meldung");

        assertEquals("Spielverhalten", ReportRenderUtil.reportTypeLabel(locale, "player").plainText());
        assertEquals("Spielverhalten", ReportRenderUtil.reportTypeLabel(locale, "Gameplay").plainText());
        assertEquals("Chat-Meldung", ReportRenderUtil.reportTypeLabel(locale, "chat").plainText());
        assertEquals("appeal", ReportRenderUtil.reportTypeLabel(locale, "appeal").plainText());
    }

    @Test
    void reportContentLinesAreWhiteInEveryReportMenuOfEveryLocale() {
        List<String> content = ReportRenderUtil.processContent(
                "Reason: Chat Abuse\n\nDetails: spamming &4red in chat");
        List<String> problems = new ArrayList<>();
        for (String localeName : LOCALES) {
            LocaleManager locale = new LocaleManager(localeName);
            for (String key : CONTENT_LORE_KEYS) {
                List<String> lore = LegacyLines.of(ReportRenderUtil.buildLore(locale, key, Collections.<String, String>emptyMap(), content));
                if (!lore.contains("§fReason: Chat Abuse") || !lore.contains("§fDetails: spamming &4red in chat"))
                    problems.add(localeName + " " + key + " " + lore);
            }
        }

        assertEquals(Collections.emptyList(), problems);
    }

    @Test
    void contentLinesCarryOnlyThePlayerText() {
        assertEquals(Arrays.asList("Reason: Chat Abuse", "", "one two three four five six seven", "eight"),
                ReportRenderUtil.processContent("**Reason:** Chat Abuse\n\none two three four five six seven eight"));
    }

    @Test
    void aReportWithoutAReportedPlayerIdHasNoReportedPlayer() {
        assertNull(ReportRenderUtil.parseReportedPlayerUuid(report("Chat Report", null)));
    }

    private static ReportsResponse.Report report(String subject, @Nullable String content) {
        return new ReportsResponse.Report("R-1", "chat", null, "Reporter", null, null, "Target", subject, content,
                "Open", "normal", null, Collections.<String>emptyList(), Collections.emptyList());
    }
}
