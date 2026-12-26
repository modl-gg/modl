package gg.modl.minecraft.core.impl.menus.staff;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.ReportApi;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.base.ReportListMenu;
import gg.modl.minecraft.core.impl.menus.base.StaffChrome;
import gg.modl.minecraft.core.impl.menus.inspect.InspectMenu;
import gg.modl.minecraft.core.impl.menus.util.InspectProfiles;
import gg.modl.minecraft.core.impl.menus.util.ListedReport;
import gg.modl.minecraft.core.impl.menus.util.ReportFilter;
import gg.modl.minecraft.core.impl.menus.util.StaffTabItems.StaffTab;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

public class StaffReportsMenu extends ReportListMenu {
    private final PanelUrl panelUrl;

    public StaffReportsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                            PanelUrl panelUrl, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        this(platform, httpClient, viewerUuid, viewerName, panelUrl, backAction, ReportFilter.OPEN_REPORTS);
    }

    private StaffReportsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                             PanelUrl panelUrl, @Nullable Consumer<CirrusPlayerWrapper> backAction, ReportFilter filter) {
        super(PluginServices.locale().text("menus.titles.staff_reports"), platform, httpClient, viewerUuid, viewerName,
                backAction, new StaffChrome(platform, httpClient, viewerUuid, viewerName, panelUrl, StaffTab.REPORTS),
                filter, httpClient.getReports(filter.getStatus(), filter.typeParameter(), ReportApi.MAX_REPORTS));
        this.panelUrl = panelUrl;
    }

    @Override
    protected StaffReportsMenu withFilter(ReportFilter changed) {
        return new StaffReportsMenu(platform, httpClient, viewerUuid, viewerName, panelUrl, backAction, changed);
    }

    @Override
    public @Nullable DisplayedMenu display(CirrusPlayerWrapper player) {
        return new StaffViewer(platform, viewerUuid).authorize(StaffRequirements.VIEW_TICKETS) ? super.display(player) : null;
    }

    @Override
    protected CirrusItem emptyPlaceholder() {
        return createEmptyPlaceholder(localeManager().text("menus.empty.staff_reports"));
    }

    @Override
    protected CirrusItem mapItem(ListedReport report) {
        return reportItem("menus.staff_report_item", report, report.getReportedPlayerName());
    }

    @Override
    protected void handleItemClick(Click click, ListedReport report) {
        if (isRightClick(click)) super.handleItemClick(click, report);
        else inspectPlayer(click, report);
    }

    private void inspectPlayer(Click click, ListedReport report) {
        if (!new StaffViewer(platform, viewerUuid).authorize(StaffRequirements.VIEW_PLAYERS)) return;
        UUID reportedPlayer = report.getReportedPlayerUuid();
        if (reportedPlayer == null) {
            sendMessage(localeManager().text("menus.common.no_reported_player"));
            return;
        }

        click.clickedMenu().close();

        CirrusPlayerWrapper viewer = click.player();
        InspectProfiles.load(platform, httpClient, viewerUuid, reportedPlayer, target ->
                new InspectMenu(platform, httpClient, viewerUuid, viewerName, target, this::reopen).display(viewer));
    }
}
