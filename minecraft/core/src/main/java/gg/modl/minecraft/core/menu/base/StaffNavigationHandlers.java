package gg.modl.minecraft.core.menu.base;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.connection.PanelUrl;
import dev.simplix.cirrus.actionhandler.ActionHandlers;
import dev.simplix.cirrus.model.Click;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.menu.staff.OnlinePlayersMenu;
import gg.modl.minecraft.core.menu.staff.RecentPunishmentsMenu;
import gg.modl.minecraft.core.menu.staff.SettingsMenu;
import gg.modl.minecraft.core.menu.staff.StaffReportsMenu;
import gg.modl.minecraft.core.menu.staff.TicketsMenu;
import gg.modl.minecraft.core.menu.base.StaffTabItems.StaffTab;
import gg.modl.minecraft.core.menu.item.BrowserLink;

import gg.modl.minecraft.core.staff.action.StaffRequirements;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class StaffNavigationHandlers {
    private StaffNavigationHandlers() {}

    public static void registerAll(
            BiConsumer<StaffTab, Consumer<Click>> registrar,
            Platform platform, ModlHttpClient httpClient,
            UUID viewerUuid, String viewerName,
            PanelUrl panelUrl) {

        registrar.accept(StaffTab.ONLINE_PLAYERS, click -> {
            OnlinePlayersMenu menu = new OnlinePlayersMenu(platform, httpClient, viewerUuid, viewerName, panelUrl, null);
            MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), click.player(), menu::display);
        });

        StaffViewer viewer = new StaffViewer(platform, viewerUuid);
        registrar.accept(StaffTab.REPORTS, viewer.guard(StaffRequirements.VIEW_TICKETS, click -> {
            StaffReportsMenu menu = new StaffReportsMenu(platform, httpClient, viewerUuid, viewerName, panelUrl, null);
            MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), click.player(), menu::display);
        }));

        registrar.accept(StaffTab.PUNISHMENTS, viewer.guard(StaffRequirements.VIEW_PLAYERS, click -> {
            RecentPunishmentsMenu menu = new RecentPunishmentsMenu(platform, httpClient, viewerUuid, viewerName, panelUrl, null);
            MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), click.player(), menu::display);
        }));

        registrar.accept(StaffTab.TICKETS, viewer.guard(StaffRequirements.VIEW_TICKETS, click -> {
            TicketsMenu menu = new TicketsMenu(platform, httpClient, viewerUuid, viewerName, panelUrl, null);
            MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), click.player(), menu::display);
        }));

        registrar.accept(StaffTab.PANEL, click -> {
            click.clickedMenu().close();
            platform.sendMessage(viewerUuid,
                    BrowserLink.of(PluginServices.locale().text("menus.staff_tabs.panel_link_label"), panelUrl.get()));
        });

        registrar.accept(StaffTab.SETTINGS, click ->
                ActionHandlers.openMenu(new SettingsMenu(platform, httpClient, viewerUuid, viewerName, panelUrl, null)).handle(click));
    }
}
