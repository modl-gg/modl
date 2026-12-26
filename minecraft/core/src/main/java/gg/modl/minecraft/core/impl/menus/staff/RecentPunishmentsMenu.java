package gg.modl.minecraft.core.impl.menus.staff;

import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.impl.menus.util.InspectProfiles;
import dev.simplix.cirrus.menu.DisplayedMenu;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.RecentPunishmentsResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.base.BaseStaffListMenu;
import gg.modl.minecraft.core.impl.menus.util.PunishmentItemRenderer;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.StaffTabItems.StaffTab;
import gg.modl.minecraft.core.punishment.RecentPunishmentMapper;
import lombok.Getter;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import java.util.function.Consumer;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.punishment.PunishmentKindText;
import gg.modl.minecraft.core.util.Uuids;

public class RecentPunishmentsMenu extends BaseStaffListMenu<RecentPunishmentsMenu.PunishmentWithPlayer> {
    private static final int SHOWN_HOURS = 48;

    @Value
    public static class PunishmentWithPlayer {
        Punishment punishment;
        @Nullable UUID playerUuid;
        String playerName;

        static PunishmentWithPlayer from(RecentPunishmentsResponse.RecentPunishment recent) {
            return new PunishmentWithPlayer(RecentPunishmentMapper.toPunishment(recent),
                    Uuids.parse(recent.getPlayerUuid()), recent.getPlayerName());
        }
    }

    private final List<PunishmentWithPlayer> recentPunishments;
    @Getter private CompletableFuture<Void> dataFuture;

    public RecentPunishmentsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                                  PanelUrl panelUrl, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        this(platform, httpClient, viewerUuid, viewerName, panelUrl, backAction, null);
    }

    public RecentPunishmentsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                                  PanelUrl panelUrl, @Nullable Consumer<CirrusPlayerWrapper> backAction,
                                  @Nullable List<PunishmentWithPlayer> preloadedData) {
        super(PluginServices.locale().text("menus.titles.recent_punishments"), platform, httpClient, viewerUuid, viewerName, panelUrl, backAction, StaffTab.PUNISHMENTS);
        this.recentPunishments = preloadedData != null ? new ArrayList<>(preloadedData) : new ArrayList<>();

        if (preloadedData == null)
            this.dataFuture = fetchRecentPunishments();
        else
            this.dataFuture = CompletableFuture.completedFuture(null);
    }

    private CompletableFuture<Void> fetchRecentPunishments() {
        return httpClient.getRecentPunishments(SHOWN_HOURS).thenAccept(response -> {
            if (!response.isSuccess() || response.getPunishments() == null) {
                throw new IllegalStateException("The recent punishments could not be loaded: status " + response.getStatus());
            }
            for (RecentPunishmentsResponse.RecentPunishment p : response.getPunishments())
                recentPunishments.add(PunishmentWithPlayer.from(p));
        });
    }

    @Override
    public @Nullable DisplayedMenu display(CirrusPlayerWrapper player) {
        return new StaffViewer(platform, viewerUuid).authorize(StaffRequirements.VIEW_PLAYERS) ? super.display(player) : null;
    }

    @Override
    protected Collection<PunishmentWithPlayer> items() {
        List<PunishmentWithPlayer> sorted = new ArrayList<>(recentPunishments);
        sorted.sort(Comparator.comparing((PunishmentWithPlayer p) -> p.getPunishment().getIssued(),
                Comparator.nullsLast(Comparator.reverseOrder())));
        return sorted;
    }

    @Override
    protected CirrusItem emptyPlaceholder() {
        return createEmptyPlaceholder(PluginServices.locale().text("menus.empty.punishments"));
    }

    @Override
    protected CirrusItem mapItem(PunishmentWithPlayer pwp) {
        Punishment punishment = pwp.getPunishment();

        ChatText typeName = PunishmentKindText.typeName(localeManager(), punishment);

        Map<String, Object> extraVars = mapOf("player", localeManager().orUnknown(pwp.getPlayerName()));

        return PunishmentItemRenderer.render(punishment, typeName, "menus.recent_item", extraVars);
    }

    @Override
    protected void handleItemClick(Click click, PunishmentWithPlayer pwp) {
        if (!new StaffViewer(platform, viewerUuid).authorize(StaffRequirements.VIEW_PLAYERS)) return;

        click.clickedMenu().close();

        UUID playerUuid = pwp.getPlayerUuid();
        if (playerUuid == null) {
            sendMessage(localeManager().text("menus.common.load_profile_failed"));
            return;
        }
        CirrusPlayerWrapper viewer = click.player();
        InspectProfiles.load(platform, httpClient, viewerUuid, playerUuid, target ->
                new StaffModifyPunishmentMenu(platform, httpClient, viewerUuid, viewerName, target.account(),
                        pwp.getPunishment(), panelUrl, this::showLoadedRows, this::showFreshRows).display(viewer));
    }

    private void showLoadedRows(CirrusPlayerWrapper player) {
        new RecentPunishmentsMenu(platform, httpClient, viewerUuid, viewerName, panelUrl, backAction, recentPunishments)
                .display(player);
    }

    private void showFreshRows(CirrusPlayerWrapper player) {
        RecentPunishmentsMenu fresh = new RecentPunishmentsMenu(platform, httpClient, viewerUuid, viewerName, panelUrl,
                backAction);
        MenuAsync.displayAfterSave(platform, fresh.getDataFuture(), player, fresh::display, this::showLoadedRows);
    }
}
