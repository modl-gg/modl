package gg.modl.minecraft.core.menu.report;

import gg.modl.minecraft.api.http.ReportApi;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.ticket.AnticheatReportLayout;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.StringUtil;
import gg.modl.minecraft.core.util.Uuids;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import gg.modl.minecraft.core.menu.item.CirrusText;
import gg.modl.minecraft.core.menu.item.ContentLore;
import gg.modl.minecraft.core.menu.item.MenuItems;
import gg.modl.minecraft.core.menu.item.OptionCycle;
import gg.modl.minecraft.core.menu.item.SkinTextureCache;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class ReportRenderUtil {

    public static final String ALL_REPORT_TYPES = "all";
    public static final String OPEN_STATUS = "open";
    public static final String CONTENT = "content";

    public static final OptionCycle REPORT_TYPE_FILTERS = OptionCycle.of("menus.common.report_filters.",
            ALL_REPORT_TYPES, "gameplay", "chat");

    public static final String GAMEPLAY_REPORT_TYPE = "gameplay";

    private static final String CLOSED_STATUS = "closed";
    private static final String DISMISS_HINT_KEY = "menus.report_actions.dismiss_hint";
    private static final String PLAYER_REPORT_TYPE = "player";
    private static final String CHAT_REPORT_TYPE = "chat";

    private ReportRenderUtil() {}

    public static ChatText reportTypeLabel(LocaleManager locale, @Nullable String type) {
        if (type == null) return locale.text("general.unknown");
        String id = type.toLowerCase(Locale.ROOT);
        if (PLAYER_REPORT_TYPE.equals(id) || GAMEPLAY_REPORT_TYPE.equals(id))
            return REPORT_TYPE_FILTERS.label(locale, GAMEPLAY_REPORT_TYPE);
        if (CHAT_REPORT_TYPE.equals(id)) return REPORT_TYPE_FILTERS.label(locale, CHAT_REPORT_TYPE);
        return ChatText.value(type);
    }

    public static List<ChatText> replayToggleLore(LocaleManager locale, boolean attached) {
        return MenuItems.loreSections(
                listOf(locale.text(attached ? "messages.report_replay_attached" : "messages.report_replay_not_attached")),
                listOf(locale.text(MenuItems.CLICK_TO_TOGGLE)));
    }

    public static List<ChatText> voiceToggleLore(LocaleManager locale, boolean attached) {
        return MenuItems.loreSections(
                listOf(locale.text(attached ? "messages.report_voice_attached" : "messages.report_voice_not_attached")),
                listOf(locale.text(MenuItems.CLICK_TO_TOGGLE)));
    }

    @Value
    public static class LinkableReport {
        String id;
        String type;
        @Nullable String reporterName;
        String content;
        @Nullable Instant date;
    }

    public static @Nullable String typeParameter(String typeFilter) {
        return ALL_REPORT_TYPES.equals(typeFilter) ? null : typeFilter;
    }

    public static String oppositeStatus(String statusFilter) {
        return OPEN_STATUS.equalsIgnoreCase(statusFilter) ? CLOSED_STATUS : OPEN_STATUS;
    }

    public static boolean matchesStatusFilter(String statusFilter, String status) {
        boolean wantOpen = OPEN_STATUS.equalsIgnoreCase(statusFilter);
        return wantOpen != isClosed(status);
    }

    public static boolean isClosed(@Nullable String status) {
        return CLOSED_STATUS.equalsIgnoreCase(status);
    }

    public static CompletableFuture<List<LinkableReport>> loadLinkableReports(ModlHttpClient httpClient, UUID targetUuid) {
        return httpClient.getPlayerReports(targetUuid, OPEN_STATUS, null, ReportApi.MAX_REPORTS).thenApply(response -> {
            List<LinkableReport> reports = new ArrayList<>();
            for (ReportsResponse.Report report : loadedReports(response)) {
                reports.add(new LinkableReport(
                        report.getId(),
                        normalizeReportType(report),
                        report.getReporterName(),
                        getReportContent(report),
                        report.getCreatedAt()
                ));
            }
            return reports;
        });
    }

    public static List<ReportsResponse.Report> loadedReports(ReportsResponse response) {
        if (!response.isSuccess() || response.getReports() == null) {
            throw new IllegalStateException("The reports could not be loaded: status " + response.getStatus());
        }
        return response.getReports();
    }

    public static List<LinkableReport> filterLinkableReports(List<LinkableReport> reports, String currentFilter) {
        if (ALL_REPORT_TYPES.equals(currentFilter)) return reports;

        List<LinkableReport> filtered = new ArrayList<>();
        for (LinkableReport report : reports)
            if (report.getType() != null && report.getType().equalsIgnoreCase(currentFilter))
                filtered.add(report);
        return filtered;
    }

    public static CirrusItem mapLinkableReport(LinkableReport report, Set<String> selectedReportIds,
                                               LocaleManager locale) {
        boolean selected = selectedReportIds.contains(report.getId());

        Map<String, Object> vars = new HashMap<>();
        vars.put("id", report.getId());
        vars.put("type", reportTypeLabel(locale, report.getType()));
        vars.put("date", report.getDate() != null ? MenuItems.formatDate(report.getDate()) : locale.orUnknown(null));
        vars.put("reporter", locale.orUnknown(report.getReporterName()));
        String localeKey = selected ? "menus.link_report_item_selected" : "menus.link_report_item_unselected";
        List<ChatText> lore = buildLore(locale, localeKey + ".lore", vars, ContentLore.of(report.getContent(), locale));
        ChatText title = locale.text(localeKey + ".title", vars);
        CirrusItemType itemType = selected ? CirrusItemType.LIME_DYE : getReportItemType(report.getType());

        return CirrusItem.of(
                itemType,
                CirrusText.element(title),
                MenuItems.lore(lore)
        );
    }

    public static void toggleReportSelection(Set<String> selectedReportIds, String reportId) {
        if (selectedReportIds.contains(reportId))
            selectedReportIds.remove(reportId);
        else
            selectedReportIds.add(reportId);
    }

    public static void toggleFilteredReportSelection(Set<String> selectedReportIds, List<LinkableReport> filtered) {
        boolean allSelected = true;
        for (LinkableReport report : filtered) {
            if (report.getId() != null && !selectedReportIds.contains(report.getId())) {
                allSelected = false;
                break;
            }
        }

        for (LinkableReport report : filtered) {
            if (report.getId() == null) continue;

            if (allSelected)
                selectedReportIds.remove(report.getId());
            else
                selectedReportIds.add(report.getId());
        }
    }

    public static CirrusItemType getReportItemType(String type) {
        if (type == null) return CirrusItemType.PAPER;
        String lower = type.toLowerCase(Locale.ROOT);
        if ("gameplay".equals(lower)) return CirrusItemType.DIAMOND_SWORD;
        if ("chat".equals(lower)) return CirrusItemType.WRITABLE_BOOK;
        return CirrusItemType.PAPER;
    }

    public static String normalizeReportType(ReportsResponse.Report report) {
        String type = report.getType() != null ? report.getType() : report.getCategory();
        if ("player".equalsIgnoreCase(type)) type = "gameplay";
        return type;
    }

    public static String getReportContent(ReportsResponse.Report report) {
        String content = report.getContent();
        return content == null || content.isEmpty() ? report.getSubject() : content;
    }

    public static @Nullable UUID parseReportedPlayerUuid(ReportsResponse.Report report) {
        return Uuids.parse(report.getReportedPlayerUuid());
    }

    public static List<ChatText> reportLore(LocaleManager locale, String localeKey, Map<String, ?> vars, String content,
                                            String status) {
        List<ChatText> lore = buildLore(locale, localeKey, vars, ContentLore.of(content, locale));
        if (!isClosed(status)) lore.add(locale.text(DISMISS_HINT_KEY));
        else if (!lore.isEmpty() && MenuItems.isSpacer(lore.get(lore.size() - 1))) lore.remove(lore.size() - 1);
        return lore;
    }

    public static List<ChatText> buildLore(LocaleManager locale, String localeKey, Map<String, ?> vars,
                                           List<ChatText> contentLines) {
        List<ChatText> templateLines = new ArrayList<>();
        for (ChatText line : locale.textLines(localeKey, vars))
            if (!line.isEmpty()) templateLines.add(line);
        return withLinePerValue(templateLines, CONTENT, contentLines);
    }

    public static List<ChatText> withLinePerValue(List<ChatText> renderedLines, String name, List<ChatText> valueLines) {
        String placeholder = "{" + name + "}";
        List<ChatText> lines = new ArrayList<>();
        for (ChatText line : renderedLines) {
            if (!line.plainText().contains(placeholder)) {
                lines.add(line);
                continue;
            }
            for (ChatText valueLine : valueLines) lines.add(line.withValues(mapOf(name, valueLine)));
        }
        return lines;
    }

    public static CirrusItem buildTargetHead(LocaleManager locale, Platform platform, AbstractPlayer target, String localeKey) {
        List<ChatText> skullLines = locale.textLines(localeKey, mapOf("player", target.getUsername()));
        CirrusItem head = MenuItems.playerHead(
                skullLines.get(0),
                skullLines.subList(1, skullLines.size())
        );
        return SkinTextureCache.applyCached(head, target.getUuid());
    }

    public static ChatText playerTitle(String titleKey, Account account) {
        return PluginServices.locale().text(titleKey, mapOf("player", getPlayerName(account)));
    }

    public static String getPlayerName(Account account) {
        if (!account.getUsernames().isEmpty()) {
            Account.Username latestDated = null;
            String fallbackName = null;

            for (Account.Username username : account.getUsernames()) {
                if (username == null || username.getUsername() == null || username.getUsername().isEmpty()) {
                    continue;
                }

                fallbackName = username.getUsername();
                if (username.getDate() == null) {
                    continue;
                }

                if (latestDated == null || username.getDate().isAfter(latestDated.getDate())) {
                    latestDated = username;
                }
            }

            if (latestDated != null) {
                return latestDated.getUsername();
            }
            if (fallbackName != null) {
                return fallbackName;
            }
        }
        return PluginServices.locale().unknownWord().plainText();
    }

    public static String extractReportDetails(String content, String subject) {
        String trigger = AnticheatReportLayout.triggerLine(content);
        return trigger != null ? cleanReportLine(trigger) : cleanReportLine(StringUtil.isBlank(content) ? subject : content);
    }

    private static String cleanReportLine(String text) {
        if (text == null || text.isEmpty()) return "";
        int idx = text.indexOf('\n');
        String line = idx >= 0 ? text.substring(0, idx).trim() : text.trim();
        return line.replace("**", "").replace("__", "").replace("~~", "");
    }
}
