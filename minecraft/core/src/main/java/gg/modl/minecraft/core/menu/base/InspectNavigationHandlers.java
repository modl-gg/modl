package gg.modl.minecraft.core.menu.base;

import dev.simplix.cirrus.actionhandler.ActionHandlers;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.menu.base.InspectTabItems.InspectTab;
import gg.modl.minecraft.core.menu.inspect.AltsMenu;
import gg.modl.minecraft.core.menu.inspect.HistoryMenu;
import gg.modl.minecraft.core.menu.inspect.InspectContext;
import gg.modl.minecraft.core.menu.inspect.NotesMenu;
import gg.modl.minecraft.core.menu.inspect.PunishMenu;
import gg.modl.minecraft.core.menu.inspect.ReportsMenu;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class InspectNavigationHandlers {
    private InspectNavigationHandlers() {}

    public static void registerAll(
            BiConsumer<InspectTab, Consumer<Click>> registrar,
            Platform platform, ModlHttpClient httpClient,
            UUID viewerUuid, String viewerName,
            InspectContext target,
            @Nullable Consumer<CirrusPlayerWrapper> backAction) {

        registrar.accept(InspectTab.NOTES, click ->
                ActionHandlers.openMenu(new NotesMenu(platform, httpClient, viewerUuid, viewerName, target, backAction)).handle(click));

        registrar.accept(InspectTab.ALTS, click -> {
            AltsMenu menu = new AltsMenu(platform, httpClient, viewerUuid, viewerName, target, backAction);
            MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), click.player(), menu::display);
        });

        registrar.accept(InspectTab.HISTORY, click -> {
            HistoryMenu menu = new HistoryMenu(platform, httpClient, viewerUuid, viewerName, target, backAction);
            MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), click.player(), menu::display);
        });

        registrar.accept(InspectTab.REPORTS, click -> {
            ReportsMenu menu = new ReportsMenu(platform, httpClient, viewerUuid, viewerName, target, backAction);
            MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), click.player(), menu::display);
        });

        registrar.accept(InspectTab.PUNISH, click -> {
            PunishMenu menu = new PunishMenu(platform, httpClient, viewerUuid, viewerName, target, backAction);
            MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), click.player(), menu::display);
        });
    }
}
