package gg.modl.minecraft.core.impl.commands.staff;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.impl.menus.inspect.ReportsMenu;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import gg.modl.minecraft.core.impl.menus.staff.StaffReportsMenu;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.staff.action.StaffActionGate;
import gg.modl.minecraft.core.staff.action.StaffActors;
import gg.modl.minecraft.core.staff.action.StaffRequirement;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.util.Pagination;
import gg.modl.minecraft.core.util.Permissions;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.command.CommandActor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class ReportsCommand {
    private static final NamedColor STATUS_OPEN_COLOR = NamedColor.GREEN, STATUS_CLOSED_COLOR = NamedColor.GRAY, STATUS_DEFAULT_COLOR = NamedColor.WHITE;
    private static final int MAX_CONTENT_LENGTH = 80, TRUNCATED_LENGTH = 77;
    private static final String OPEN_STATUS = "open", PLAYER_ENTRY_KEY = "print.reports.entry",
            OPEN_ENTRY_KEY = "print.reports.open_entry";

    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final PanelUrl panelUrl;
    private final StaffActionGate staffActionGate;

    @Command("reports")
    @Description("Open the reports menu (for a player or all open reports), or use -p to print to chat")
    @StaffOnly
    @RequiresPermission(Permissions.TICKET_VIEW_ALL)
    public void reports(CommandActor actor, @Optional @Named("player") @Nullable String playerQuery, @Optional @Nullable String flags) {
        String player = playerQuery == null || playerQuery.isEmpty() ? null : playerQuery;
        String printFlags = flags;
        if (player != null && Pagination.isPrintFlag(player)) {
            printFlags = joinFlags(player, flags);
            player = null;
        }
        int page = Pagination.parsePrintFlags(printFlags);
        StaffRequirement requirement = player != null ? StaffRequirements.VIEW_PLAYER_REPORTS : StaffRequirements.VIEW_TICKETS;
        if (!staffActionGate.authorize(StaffActors.of(actor), requirement)) return;

        if (CommandUtil.rendersAsText(actor, platform, page > 0)) {
            int shownPage = Math.max(1, page);
            if (player != null) printPlayerReports(actor, player, shownPage);
            else printOpenReports(actor, shownPage);
            return;
        }

        UUID senderUuid = actor.uniqueId();

        if (player == null) {
            openStaffReportsMenu(senderUuid);
            return;
        }

        ProfileMenuOpener.openProfileMenu(actor, httpClientHolder.getClient(), platform, cache, localeManager, player,
                (target, senderName, viewer) -> {
                    ReportsMenu menu = new ReportsMenu(
                        platform, httpClientHolder.getClient(), senderUuid, senderName, target, null);
                    MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), viewer, menu::display);
                });
    }

    private void printPlayerReports(CommandActor actor, String playerQuery, int page) {

        PlayerLookupRequest request = PlayerLookupRequest.builder().query(playerQuery).build();

        httpClientHolder.getClient().lookupPlayer(request).thenAccept(response -> {
            if (response.isSuccess() && response.getData() != null) {
                String playerName = response.getData().getCurrentUsername();
                UUID targetUuid = UUID.fromString(response.getData().getMinecraftUuid());

                httpClientHolder.getClient().getPlayerReports(targetUuid, "all").thenAccept(reportsResponse -> {
                    if (reportsResponse.isSuccess()) {
                        displayReports(actor, playerName, reportsResponse.getReports(), page);
                    } else displayReports(actor, playerName, listOf(), page);
                }).exceptionally(throwable -> {
                    if (throwable.getCause() instanceof PanelUnavailableException) {
                        ChatTextActor.reply(actor, localeManager.text("api_errors.panel_unavailable"));
                    } else displayReports(actor, playerName, listOf(), page);

                    return null;
                });
            } else ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
        }).exceptionally(throwable -> {
            CommandUtil.handleException(actor, throwable, localeManager);
            return null;
        });
    }

    private void printOpenReports(CommandActor actor, int page) {
        httpClientHolder.getClient().getReports(OPEN_STATUS).thenAccept(response -> printReports(actor,
                localeManager.text("print.reports.open_header"), OPEN_ENTRY_KEY, newestFirst(response), page))
                .exceptionally(throwable -> CommandUtil.handleException(actor, throwable, localeManager, "print.reports.error"));
    }

    private static List<ReportsResponse.Report> newestFirst(ReportsResponse response) {
        if (!response.isSuccess() || response.getReports() == null) return listOf();
        List<ReportsResponse.Report> reports = new ArrayList<>(response.getReports());
        reports.sort(Comparator.comparing(ReportsResponse.Report::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return reports;
    }

    private static String joinFlags(String first, @Nullable String rest) {
        return rest == null ? first : first + " " + rest;
    }

    private static final int ENTRIES_PER_PAGE = 8;

    private void displayReports(CommandActor actor, String playerName, @Nullable List<ReportsResponse.Report> reports, int page) {
        printReports(actor, localeManager.text("print.reports.header", mapOf("player", playerName)),
                PLAYER_ENTRY_KEY, reports == null ? listOf() : reports, page);
    }

    private void printReports(CommandActor actor, ChatText header, String entryKey, List<ReportsResponse.Report> reports, int page) {
        ChatTextActor.reply(actor, header);

        if (reports.isEmpty()) ChatTextActor.reply(actor, localeManager.text("print.reports.empty"));
        else PaginatedChatPrinter.printPageWithTotal(actor, localeManager, reports, ENTRIES_PER_PAGE, page,
                "print.reports.total", (index, ordinal) -> replyReportEntry(actor, entryKey, reports.get(index), ordinal));

        ChatTextActor.reply(actor, localeManager.text("print.reports.footer"));
    }

    private void replyReportEntry(CommandActor actor, String entryKey, ReportsResponse.Report report, int ordinal) {
        String date = localeManager.formatDate(report.getCreatedAt());
        String id = report.getId() != null ? report.getId() : "?";
        String status = report.getStatus() != null ? report.getStatus() : localeManager.getUnknownWord();
        ChatText type = ReportRenderUtil.reportTypeLabel(localeManager, report.getType());
        String reporter = report.getReporterName() != null ? report.getReporterName() : localeManager.getUnknownWord();
        String reported = report.getReportedPlayerName() != null ? report.getReportedPlayerName() : localeManager.getUnknownWord();

        String statusLower = status.toLowerCase(Locale.ROOT);
        ChatText coloredStatus;
        if ("open".equals(statusLower)) {
            coloredStatus = localeManager.text("print.reports.status_open").colored(STATUS_OPEN_COLOR);
        } else if ("closed".equals(statusLower)) {
            coloredStatus = localeManager.text("print.reports.status_closed").colored(STATUS_CLOSED_COLOR);
        } else {
            coloredStatus = ChatText.literal(status).colored(STATUS_DEFAULT_COLOR);
        }

        ChatTextActor.reply(actor, localeManager.text(entryKey, mapOf(
                "ordinal", String.valueOf(ordinal),
                "date", date,
                "id", id,
                "status", coloredStatus,
                "type", type,
                "reporter", reporter,
                "player", reported
        )));

        String content = report.getSubject() != null ? report.getSubject() : (report.getContent() != null ? report.getContent() : null);
        if (content != null && !content.isEmpty()) {
            if (content.length() > MAX_CONTENT_LENGTH) {
                content = content.substring(0, TRUNCATED_LENGTH) + "...";
            }

            ChatTextActor.reply(actor, localeManager.text("print.reports.entry_content", mapOf("content", content)));
        }
    }

    private void openStaffReportsMenu(UUID senderUuid) {
        boolean isAdmin = cache.hasPermission(senderUuid, Permissions.ADMIN);
        String senderName = CommandUtil.resolveSenderName(senderUuid, cache, platform);

        StaffReportsMenu menu = new StaffReportsMenu(
            platform, httpClientHolder.getClient(), senderUuid, senderName,
            isAdmin, panelUrl, null
        );
        CirrusPlayerWrapper player = platform.getPlayerWrapper(senderUuid);
        if (player != null) MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), player, menu::display);
    }

}

