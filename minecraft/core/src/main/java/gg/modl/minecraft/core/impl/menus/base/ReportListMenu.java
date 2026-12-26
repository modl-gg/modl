package gg.modl.minecraft.core.impl.menus.base;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.impl.menus.util.ListedReport;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.impl.menus.util.ReportDismissal;
import gg.modl.minecraft.core.impl.menus.util.ReportFilter;
import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import gg.modl.minecraft.core.impl.menus.util.TicketStatusLabel;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.NewestFirst;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public abstract class ReportListMenu extends ChromeListMenu<ListedReport> {
    private final List<ListedReport> reports = new ArrayList<>();
    private final ReportFilter filter;
    @Getter private final CompletableFuture<Void> dataFuture;

    protected ReportListMenu(ChatText title, Platform platform, ModlHttpClient httpClient, UUID viewerUuid,
                             String viewerName, @Nullable Consumer<CirrusPlayerWrapper> backAction, MenuChrome chrome,
                             ReportFilter filter, CompletableFuture<ReportsResponse> response) {
        super(title, platform, httpClient, viewerUuid, viewerName, backAction, chrome);
        this.filter = filter;
        this.dataFuture = response.thenAccept(loaded -> reports.addAll(ListedReport.allOf(loaded)));
    }

    protected abstract ReportListMenu withFilter(ReportFilter changed);

    protected final void reopen(CirrusPlayerWrapper player) {
        open(withFilter(filter), player);
    }

    @Override
    protected Map<Integer, CirrusItem> intercept(int menuSize) {
        Map<Integer, CirrusItem> items = super.intercept(menuSize);

        items.put(MenuSlots.FILTER_BUTTON, MenuItems.filterButton(ReportRenderUtil.REPORT_TYPE_FILTERS, filter.getType(),
                filter.getStatus(), "menus.common.items_reports"));

        return items;
    }

    @Override
    protected Collection<ListedReport> items() {
        List<ListedReport> filtered = new ArrayList<>();
        for (ListedReport report : reports)
            if (filter.includes(report)) filtered.add(report);
        return NewestFirst.of(filtered, ListedReport::getDate);
    }

    protected final CirrusItem reportItem(String localeKey, ListedReport report, @Nullable String reportedPlayerName) {
        LocaleManager locale = localeManager();

        Map<String, Object> vars = new HashMap<>();
        vars.put("id", report.getId());
        vars.put("type", ReportRenderUtil.reportTypeLabel(locale, report.getType()));
        vars.put("reporter", locale.orUnknown(report.getReporterName()));
        vars.put("reported", locale.orUnknown(reportedPlayerName));
        vars.put("date", MenuItems.formatDate(report.getDate()));
        vars.put("status", TicketStatusLabel.of(locale, report.getStatus()));
        List<ChatText> lore = ReportRenderUtil.reportLore(locale, localeKey + ".lore", vars, report.getContent(),
                report.getStatus());

        return CirrusItem.of(
                ReportRenderUtil.getReportItemType(report.getType()),
                CirrusText.element(locale.text(localeKey + ".title", vars)),
                MenuItems.lore(lore)
        );
    }

    @Override
    protected void handleItemClick(Click click, ListedReport report) {
        if (isRightClick(click) && !ReportRenderUtil.isClosed(report.getStatus())) dismissReport(click, report);
    }

    protected static boolean isRightClick(Click click) {
        return click.clickType().equals(CirrusClickType.RIGHT_CLICK);
    }

    private void dismissReport(Click click, ListedReport report) {
        int page = currentPageIndex().get();
        ReportDismissal.dismiss(platform, httpClient, viewerUuid, viewerName, report.getId(),
                () -> open(onPage(withFilter(filter), page), click.player()));
    }

    @Override
    protected void registerActionHandlers() {
        super.registerActionHandlers();

        registerActionHandler("filter", this::handleFilter);
    }

    private void handleFilter(Click click) {
        open(withFilter(isRightClick(click) ? filter.oppositeStatus() : filter.nextType()), click.player());
    }

    private void open(ReportListMenu menu, CirrusPlayerWrapper player) {
        MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), player, menu::display);
    }
}
