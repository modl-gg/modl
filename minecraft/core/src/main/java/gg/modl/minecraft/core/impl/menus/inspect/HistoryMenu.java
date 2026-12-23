package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.actionhandler.ActionHandlers;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.base.PaginatedInspectListMenu;
import gg.modl.minecraft.core.impl.menus.pagination.PaginatedDataSource.FetchResult;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.InspectTabItems.InspectTab;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.PunishmentItemRenderer;
import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.punishment.PunishmentKindText;

public class HistoryMenu extends PaginatedInspectListMenu<Punishment> {
    private static final int PAGE_SIZE = 7;

    private final CompletableFuture<Map<Integer, String>> typeNames;
    @Getter private final CompletableFuture<Void> dataFuture;

    public HistoryMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                       InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        super(ReportRenderUtil.playerTitle("menus.titles.history", target.account()), platform, httpClient, viewerUuid, viewerName, target, backAction, InspectTab.HISTORY, PAGE_SIZE);
        this.typeNames = loadTypeNames(httpClient);
        dataSource.initialize(Collections.emptyList(), target.punishmentCount());
        CompletableFuture<Void> types = typeNames.thenApply(names -> null);
        this.dataFuture = target.punishmentCount() > 0
                ? CompletableFuture.allOf(types, dataSource.fetchNext())
                : types;
    }

    private HistoryMenu(HistoryMenu session) {
        super(ReportRenderUtil.playerTitle("menus.titles.history", session.target.account()), session.platform,
                session.httpClient, session.viewerUuid, session.viewerName, session.target, session.backAction,
                InspectTab.HISTORY, PAGE_SIZE);
        this.typeNames = session.typeNames;
        dataSource.initialize(session.dataSource.getAllLoadedItems(), session.dataSource.getTotalCount());
        this.dataFuture = typeNames.thenApply(names -> null);
    }

    private static CompletableFuture<Map<Integer, String>> loadTypeNames(ModlHttpClient httpClient) {
        return httpClient.getPunishmentTypes().thenApply(response -> {
            Map<Integer, String> names = new HashMap<>();
            if (response.isSuccess() && response.getData() != null) {
                for (PunishmentTypesResponse.PunishmentTypeData type : response.getData()) {
                    if (type.getName() != null) names.put(type.getOrdinal(), type.getName());
                }
            }
            return names;
        }).exceptionally(e -> Collections.emptyMap());
    }

    @Override
    protected void openLoadedPage(Click click, int nextPage) {
        HistoryMenu newMenu = new HistoryMenu(this);
        newMenu.setInitialPage(nextPage);
        MenuAsync.displayWhenLoaded(platform, newMenu.getDataFuture(), click.player(), newMenu::display);
    }

    @Override
    protected CompletableFuture<FetchResult<Punishment>> fetchPage(int page, int limit) {
        return httpClient.getPlayerPunishments(targetUuid, page, limit).thenApply(response -> {
            if (response.getStatus() != 200) {
                throw new IllegalStateException("The punishment history page answered " + response.getStatus());
            }
            return new FetchResult<>(response.getPunishments(), response.getTotalCount());
        });
    }

    @Override
    protected CirrusItem emptyPlaceholder() {
        return createEmptyPlaceholder(PluginServices.locale().text("menus.empty.history"));
    }

    @Override
    protected CirrusItem mapItem(Punishment punishment) {
        return PunishmentItemRenderer.render(punishment, getTypeName(punishment),
                "menus.history_item", Collections.emptyMap());
    }

    private ChatText getTypeName(Punishment punishment) {
        String name = typeNames.getNow(Collections.emptyMap()).get(punishment.getTypeOrdinal());
        return name != null ? ChatText.literal(name) : PunishmentKindText.typeName(localeManager(), punishment);
    }

    @Override
    protected void handleItemClick(Click click, Punishment punishment) {
        ActionHandlers.openMenu(
                new ModifyPunishmentMenu(platform, httpClient, viewerUuid, viewerName, target, punishment, backAction,
                        p -> {
                            HistoryMenu m = new HistoryMenu(platform, httpClient, viewerUuid, viewerName, target, backAction);
                            MenuAsync.displayWhenLoaded(platform, m.getDataFuture(), p, m::display);
                        }))
                .handle(click);
    }
}
