package gg.modl.minecraft.core.menu.inspect;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.ReportApi;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.menu.base.InspectChrome;
import gg.modl.minecraft.core.menu.base.InspectTabItems.InspectTab;
import gg.modl.minecraft.core.menu.base.StaffViewer;
import gg.modl.minecraft.core.menu.report.ListedReport;
import gg.modl.minecraft.core.menu.report.ReportFilter;
import gg.modl.minecraft.core.menu.report.ReportListMenu;
import gg.modl.minecraft.core.menu.report.ReportRenderUtil;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

public class ReportsMenu extends ReportListMenu {
    private final InspectContext target;

    public ReportsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                       InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        this(platform, httpClient, viewerUuid, viewerName, target, backAction, ReportFilter.OPEN_REPORTS);
    }

    private ReportsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                        InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction, ReportFilter filter) {
        super(ReportRenderUtil.playerTitle("menus.titles.reports", target.account()), platform, httpClient, viewerUuid,
                viewerName, backAction,
                new InspectChrome(platform, httpClient, viewerUuid, viewerName, target, backAction, InspectTab.REPORTS),
                filter,
                httpClient.getPlayerReports(target.account().getMinecraftUuid(), filter.getStatus(), filter.typeParameter(),
                        ReportApi.MAX_REPORTS));
        this.target = target;
    }

    @Override
    protected ReportsMenu withFilter(ReportFilter changed) {
        return new ReportsMenu(platform, httpClient, viewerUuid, viewerName, target, backAction, changed);
    }

    @Override
    public @Nullable DisplayedMenu display(CirrusPlayerWrapper player) {
        return new StaffViewer(platform, viewerUuid).authorize(StaffRequirements.VIEW_PLAYER_REPORTS) ? super.display(player) : null;
    }

    @Override
    protected CirrusItem emptyPlaceholder() {
        return createEmptyPlaceholder(localeManager().text("menus.empty.reports"));
    }

    @Override
    protected CirrusItem mapItem(ListedReport report) {
        return reportItem("menus.report_item", report, ReportRenderUtil.getPlayerName(target.account()));
    }
}
