package gg.modl.minecraft.core.impl.menus.util;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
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

class MenuItemsTest {
    private LocaleManager locale;
    private @Nullable PluginServices services;

    @BeforeEach
    void installServices() {
        locale = new LocaleManager();
        services = TestPluginServices.install(new Cache(new CachedProfileRegistry()), locale);
    }

    @AfterEach
    void uninstallServices() {
        if (services != null) PluginServices.uninstall(services);
    }

    @Test
    void navigationButtonsReadTheirLabelsFromTheLocale() {
        assertEquals(locale.getMessage("menus.common.back"), name(MenuItems.backButton()));
        assertEquals(locale.getMessageList("menus.common.back_lore"), lore(MenuItems.backButton()));
        assertEquals(locale.getMessage("menus.common.previous_page"), name(MenuItems.previousPageButton()));
        assertEquals(locale.getMessage("menus.common.next_page"), name(MenuItems.nextPageButton()));
    }

    @Test
    void reportFilterButtonListsLocalizedOptionsAndMarksTheCurrentOne() {
        CirrusItem button = MenuItems.filterButton(ReportRenderUtil.REPORT_TYPE_FILTERS, "gameplay", "open",
                "menus.common.items_reports");

        assertEquals(locale.getMessage("menus.common.filter"), name(button));
        assertEquals(Arrays.asList(
                locale.getMessage("menus.common.filter_by_type"),
                "",
                option("menus.common.option_unselected", "menus.common.report_filters.all"),
                option("menus.common.option_selected", "menus.common.report_filters.gameplay"),
                option("menus.common.option_unselected", "menus.common.report_filters.chat"),
                "",
                locale.getMessage("menus.common.cycle_filters"),
                locale.getMessage("menus.common.status_right_click_toggle",
                        status("menus.common.status_closed", "menus.common.items_reports"))
        ), lore(button));
    }

    @Test
    void statusToggleButtonShowsCurrentAndOppositeStatus() {
        CirrusItem button = MenuItems.statusToggleButton("closed", "menus.common.items_tickets");

        assertEquals(Arrays.asList(
                locale.getMessage("menus.common.status_showing",
                        status("menus.common.status_closed", "menus.common.items_tickets")),
                "",
                locale.getMessage("menus.common.status_click_toggle",
                        status("menus.common.status_open", "menus.common.items_tickets"))
        ), lore(button));
    }

    @Test
    void formatDurationUsesLocalizedPermanentWord() {
        assertEquals(locale.getMessage("general.permanent"), MenuItems.formatDuration(null).legacyText());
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
                MenuItems.substitute("&7Status: {status} {missing}", mapOf("status", ChatText.literal("OPEN").colored(NamedColor.GREEN))));
    }

    @Test
    void substituteInsertsAStringValueAsLiteralText() {
        assertEquals("\u00a77Status: \uff06cX<red>",
                MenuItems.substitute("&7Status: {status}", mapOf("status", "&c\u00a7lX<red>")));
    }

    @Test
    void substituteDoesNotExpandPlaceholdersInsideValues() {
        assertEquals("{reason} by Staff",
                MenuItems.substitute("{note} by {issuer}", mapOf("note", "{reason}", "issuer", "Staff", "reason", "spam")));
    }

    @Test
    void renderLoreSplitsMultiLineRenderedValuesIntoSeparateLines() {
        assertEquals(Arrays.asList("\u00a77Notes:", "\u00a77first", "\u00a77\uff06csecond", "\u00a77Id: {id}"),
                MenuItems.renderLore(Arrays.asList("&7Notes:", "&7{notes}", "&7Id: {id}"),
                        mapOf("notes", ChatText.literal("first\n&c\u00a7lsecond"))));
    }

    @Test
    void aStringValueCannotAddLoreLines() {
        assertEquals(Arrays.asList("\u00a77Notes: first\uff06csecond"),
                MenuItems.renderLore(Arrays.asList("&7Notes: {notes}"), mapOf("notes", "first\n&c\u00a7lsecond")));
    }

    @Test
    void optionCycleWrapsAndFallsBackToTheFirstOption() {
        assertEquals("chat", ReportRenderUtil.REPORT_TYPE_FILTERS.next("gameplay"));
        assertEquals("all", ReportRenderUtil.REPORT_TYPE_FILTERS.next("chat"));
        assertEquals("all", ReportRenderUtil.REPORT_TYPE_FILTERS.next("unknown"));
    }

    private String option(String lineKey, String labelKey) {
        return locale.getMessage(lineKey, Collections.singletonMap("option", locale.getMessage(labelKey)));
    }

    private Map<String, String> status(String statusKey, String itemsKey) {
        return mapOf("status", locale.getMessage(statusKey), "items", locale.getMessage(itemsKey));
    }

    private static String name(CirrusItem item) {
        return item.displayName().asLegacyText();
    }

    private static List<String> lore(CirrusItem item) {
        return item.lore().stream().map(CirrusChatElement::asLegacyText).collect(Collectors.toList());
    }
}
