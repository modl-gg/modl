package gg.modl.minecraft.core.menu.item;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.menu.report.ReportRenderUtil;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.LegacyLines;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import java.util.ArrayList;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuItemsTest {
    private LocaleManager locale;
    private @Nullable PluginServices services;

    @BeforeEach
    void installServices() {
        locale = new LocaleManager();
        services = TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), locale);
    }

    @AfterEach
    void uninstallServices() {
        if (services != null) PluginServices.uninstall(services);
    }

    @Test
    void navigationButtonsReadTheirLabelsFromTheLocale() {
        assertEquals(locale.text("menus.common.back").legacyText(), name(MenuItems.backButton()));
        assertEquals(LegacyLines.of(locale.textLines("menus.common.back_lore")), lore(MenuItems.backButton()));
        assertEquals(locale.text("menus.common.previous_page").legacyText(), name(MenuItems.previousPageButton()));
        assertEquals(locale.text("menus.common.next_page").legacyText(), name(MenuItems.nextPageButton()));
    }

    @Test
    void reportFilterButtonListsLocalizedOptionsAndMarksTheCurrentOne() {
        CirrusItem button = MenuItems.filterButton(ReportRenderUtil.REPORT_TYPE_FILTERS, "gameplay", "open",
                "menus.common.items_reports");

        assertEquals(locale.text("menus.common.filter").legacyText(), name(button));
        assertEquals(Arrays.asList(
                locale.text("menus.common.filter_by_type").legacyText(),
                "",
                option("menus.common.option_unselected", "menus.common.report_filters.all"),
                option("menus.common.option_selected", "menus.common.report_filters.gameplay"),
                option("menus.common.option_unselected", "menus.common.report_filters.chat"),
                "",
                locale.text("menus.common.cycle_filters").legacyText(),
                locale.text("menus.common.status_right_click_toggle",
                        status("menus.common.status_closed", "menus.common.items_reports")).legacyText()
        ), lore(button));
    }

    @Test
    void statusToggleButtonShowsCurrentAndOppositeStatus() {
        CirrusItem button = MenuItems.statusToggleButton("closed", "menus.common.items_tickets");

        assertEquals(Arrays.asList(
                locale.text("menus.common.status_showing",
                        status("menus.common.status_closed", "menus.common.items_tickets")).legacyText(),
                "",
                locale.text("menus.common.status_click_toggle",
                        status("menus.common.status_open", "menus.common.items_tickets")).legacyText()
        ), lore(button));
    }

    @Test
    void formatDurationUsesLocalizedPermanentWord() {
        assertEquals(locale.text("general.permanent").legacyText(), MenuItems.formatDuration(null).legacyText());
    }

    @Test
    void formatDurationUsesTheConfiguredDurationFormat() {
        assertEquals("0s", MenuItems.formatDuration(0L).legacyText());
        assertEquals("1h 30m", MenuItems.formatDuration(90 * 60 * 1000L).legacyText());
        assertEquals(locale.formatSpan(3_723_000L).legacyText(), MenuItems.formatDuration(3_723_000L).legacyText());
    }

    @Test
    void substituteFillsKnownPlaceholdersAndKeepsUnknownOnes() {
        assertEquals("\u00a77Status: \u00a7aOPEN {missing}",
                ChatText.fromLegacy("&7Status: {status} {missing}").withValues(mapOf("status", ChatText.literal("OPEN").colored(NamedColor.GREEN))).legacyText());
    }

    @Test
    void substituteInsertsAStringValueAsLiteralText() {
        assertEquals("\u00a77Status: &cX<red>",
                ChatText.fromLegacy("&7Status: {status}").withValues(mapOf("status", "&c\u00a7lX<red>")).legacyText());
    }

    @Test
    void substituteDoesNotExpandPlaceholdersInsideValues() {
        assertEquals("{reason} by Staff",
                ChatText.fromLegacy("{note} by {issuer}").withValues(mapOf("note", "{reason}", "issuer", "Staff", "reason", "spam")).legacyText());
    }

    @Test
    void renderLoreSplitsMultiLineRenderedValuesIntoSeparateLines() {
        assertEquals(Arrays.asList("\u00a77Notes:", "\u00a77first", "\u00a77&csecond", "\u00a77Id: {id}"),
                LegacyLines.of(MenuItems.renderLore(templates("&7Notes:", "&7{notes}", "&7Id: {id}"),
                        mapOf("notes", ChatText.literal("first\n&c\u00a7lsecond")))));
    }

    @Test
    void aStringValueCannotAddLoreLines() {
        assertEquals(Arrays.asList("\u00a77Notes: first&csecond"),
                LegacyLines.of(MenuItems.renderLore(templates("&7Notes: {notes}"), mapOf("notes", "first\n&c\u00a7lsecond"))));
    }

    @Test
    void optionCycleWrapsAndFallsBackToTheFirstOption() {
        assertEquals("chat", ReportRenderUtil.REPORT_TYPE_FILTERS.next("gameplay"));
        assertEquals("all", ReportRenderUtil.REPORT_TYPE_FILTERS.next("chat"));
        assertEquals("all", ReportRenderUtil.REPORT_TYPE_FILTERS.next("unknown"));
    }

    private String option(String lineKey, String labelKey) {
        return locale.text(lineKey, Collections.singletonMap("option", locale.text(labelKey).legacyText())).legacyText();
    }

    @Test
    void placeholderValueIsBlankOnlyWhenItRendersNothing() {
        assertTrue(MenuItems.isBlank(null));
        assertTrue(MenuItems.isBlank("  "));
        assertTrue(MenuItems.isBlank(ChatText.literal(" ").colored(NamedColor.GRAY)));
        assertFalse(MenuItems.isBlank("&7"));
        assertFalse(MenuItems.isBlank(0));
    }

    private Map<String, String> status(String statusKey, String itemsKey) {
        return mapOf("status", locale.text(statusKey).legacyText(), "items", locale.text(itemsKey).legacyText());
    }

    private static String name(CirrusItem item) {
        return item.displayName().asLegacyText();
    }

    private static List<String> lore(CirrusItem item) {
        return item.lore().stream().map(CirrusChatElement::asLegacyText).collect(Collectors.toList());
    }

    private static List<ChatText> templates(String... lines) {
        List<ChatText> templates = new ArrayList<>();
        for (String line : lines) templates.add(ChatText.fromLegacy(line));
        return templates;
    }
}
