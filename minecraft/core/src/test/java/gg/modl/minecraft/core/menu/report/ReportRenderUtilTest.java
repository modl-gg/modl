package gg.modl.minecraft.core.menu.report;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.api.http.response.TicketsResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.menu.item.ContentLore;
import gg.modl.minecraft.core.menu.punishment.LinkedTicketItems;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.BundledLocales;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.LegacyLines;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportRenderUtilTest {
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
        assertEquals("Chat Report", ReportRenderUtil.extractReportDetails("", "Chat Report"));
    }

    @Test
    void theLinkableReportsAreTheOpenOnesAndAFailedLoadFails() {
        CompletableFuture<ReportsResponse> answer = new CompletableFuture<>();
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            protected CompletableFuture<ReportsResponse> playerReports() {
                return answer;
            }
        };

        CompletableFuture<List<ReportRenderUtil.LinkableReport>> reports =
                ReportRenderUtil.loadLinkableReports(client, UUID.randomUUID());
        answer.completeExceptionally(new IllegalStateException("unavailable"));

        assertEquals(Collections.singletonList("player reports status=open type=null limit=100"), client.listRequests());
        assertTrue(reports.isCompletedExceptionally());
    }

    @Test
    void anUnsuccessfulReportAnswerIsNotAnEmptyList() {
        assertThrows(IllegalStateException.class,
                () -> ReportRenderUtil.loadedReports(new ReportsResponse(Collections.emptyList(), 403)));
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
        List<String> problems = new ArrayList<>();
        for (String localeName : BundledLocales.names()) {
            LocaleManager locale = new LocaleManager(localeName);
            List<ChatText> content = ContentLore.of("Reason: Chat Abuse\n\nDetails: spamming &4red in chat", locale);
            for (String key : CONTENT_LORE_KEYS) {
                List<String> lore = LegacyLines.of(ReportRenderUtil.buildLore(locale, key, Collections.<String, String>emptyMap(), content));
                if (!lore.contains("§fReason: Chat Abuse") || !lore.contains("§fDetails: spamming &4red in chat"))
                    problems.add(localeName + " " + key + " " + lore);
            }
        }

        assertEquals(Collections.emptyList(), problems);
    }

    @Test
    void aReportAndALinkedTicketRenderTheSameContentAlike() {
        String content = "# Cheating\n**Flies** over the [wall](https://example.com)";
        LocaleManager locale = new LocaleManager();
        PluginServices services = TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), locale);
        try {
            List<String> report = lore(ReportRenderUtil.mapLinkableReport(new ReportRenderUtil.LinkableReport("R-1", "chat",
                    "Reporter", content, null), Collections.emptySet(), locale));
            List<String> ticket = lore(LinkedTicketItems.mapTicket(TicketsResponse.Ticket.builder().id("T-1").type("chat")
                    .status("Open").firstReplyContent(content).build()));

            for (List<String> lore : Arrays.asList(report, ticket)) {
                assertTrue(lore.contains("\u00a7fCheating"), lore.toString());
                assertTrue(lore.contains("\u00a7fFlies over the wall"), lore.toString());
            }
        } finally {
            PluginServices.uninstall(services);
        }
    }

    @Test
    void aReportWithoutAReporterNameShowsTheLocaleTextForUnknown() {
        MapLocaleManager locale = new MapLocaleManager().put("general.unknown", "Unbekannt")
                .put("menus.link_report_item_unselected.title", "By {reporter}");

        CirrusItem item = ReportRenderUtil.mapLinkableReport(
                new ReportRenderUtil.LinkableReport("R-1", "chat", null, "", null), Collections.emptySet(), locale);

        assertTrue(item.displayName().asLegacyText().endsWith("By Unbekannt"), item.displayName().asLegacyText());
    }

    @Test
    void onlyAnOpenReportOffersTheDismissal() {
        MapLocaleManager locale = new MapLocaleManager().put("menus.report_actions.dismiss_hint", "Right-click to dismiss");

        List<String> open = LegacyLines.of(ReportRenderUtil.reportLore(locale, "menus.report_item.lore",
                Collections.<String, String>emptyMap(), "", "Open"));
        List<String> closed = LegacyLines.of(ReportRenderUtil.reportLore(locale, "menus.report_item.lore",
                Collections.<String, String>emptyMap(), "", "Closed"));

        assertEquals("Right-click to dismiss", open.get(open.size() - 1));
        assertFalse(closed.contains("Right-click to dismiss"));
    }

    @Test
    void aReportWithoutAReportedPlayerIdHasNoReportedPlayer() {
        assertNull(ReportRenderUtil.parseReportedPlayerUuid(report("Chat Report", null)));
    }

    private static List<String> lore(CirrusItem item) {
        return item.lore().stream().map(CirrusChatElement::asLegacyText).collect(Collectors.toList());
    }

    private static ReportsResponse.Report report(String subject, @Nullable String content) {
        return new ReportsResponse.Report("R-1", "chat", null, "Reporter", null, null, "Target", subject, content,
                "Open", "normal", null, Collections.emptyList());
    }
}
