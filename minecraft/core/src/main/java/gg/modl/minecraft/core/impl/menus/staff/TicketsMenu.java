package gg.modl.minecraft.core.impl.menus.staff;

import gg.modl.minecraft.core.impl.menus.util.LinkedTicketItems;
import gg.modl.minecraft.api.http.TicketApi;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.TicketsResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.base.BaseStaffListMenu;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.BrowserLink;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.StaffTabItems.StaffTab;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.impl.menus.util.TicketStatusLabel;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.NewestFirst;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public class TicketsMenu extends BaseStaffListMenu<TicketsMenu.Ticket> {
    @Getter
    public static class Ticket {
        private final String id;
        private final @Nullable String playerName, title;
        private final @Nullable Instant created;
        private final String status;
        private final boolean hasStaffResponse;

        public Ticket(String id, @Nullable String playerName, @Nullable String title, @Nullable Instant created,
                      String status, boolean hasStaffResponse) {
            this.id = id;
            this.playerName = playerName;
            this.title = title;
            this.created = created;
            this.status = status;
            this.hasStaffResponse = hasStaffResponse;
        }
    }

    private final List<Ticket> tickets = new ArrayList<>();
    private final String currentStatusFilter;
    @Getter private CompletableFuture<Void> dataFuture;

    public TicketsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                       PanelUrl panelUrl, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        this(platform, httpClient, viewerUuid, viewerName, panelUrl, backAction, ReportRenderUtil.OPEN_STATUS);
    }

    private TicketsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                        PanelUrl panelUrl, @Nullable Consumer<CirrusPlayerWrapper> backAction, String statusFilter) {
        super(PluginServices.locale().text("menus.titles.support_tickets"), platform, httpClient, viewerUuid, viewerName, panelUrl, backAction, StaffTab.TICKETS);
        this.currentStatusFilter = statusFilter;
        this.dataFuture = fetchTickets();
    }

    private CompletableFuture<Void> fetchTickets() {
        return httpClient.getTickets(currentStatusFilter, null, TicketApi.MAX_TICKETS).thenAccept(response -> {
            for (TicketsResponse.Ticket ticket : LinkedTicketItems.loadedTickets(response)) {
                tickets.add(new Ticket(
                        ticket.getId(),
                        ticket.getPlayerName(),
                        ticket.getSubject(),
                        ticket.getCreatedAt(),
                        ticket.getStatus(),
                        ticket.isHasStaffResponse()
                ));
            }
        });
    }

    @Override
    public @Nullable DisplayedMenu display(CirrusPlayerWrapper player) {
        return new StaffViewer(platform, viewerUuid).authorize(StaffRequirements.VIEW_TICKETS) ? super.display(player) : null;
    }

    @Override
    protected Map<Integer, CirrusItem> intercept(int menuSize) {
        Map<Integer, CirrusItem> items = super.intercept(menuSize);

        items.put(MenuSlots.FILTER_BUTTON, MenuItems.statusToggleButton(currentStatusFilter, "menus.common.items_tickets"));

        return items;
    }

    @Override
    protected Collection<Ticket> items() {
        List<Ticket> filtered = new ArrayList<>();

        for (Ticket ticket : tickets) {
            if (ReportRenderUtil.matchesStatusFilter(currentStatusFilter, ticket.getStatus()))
                filtered.add(ticket);
        }

        return NewestFirst.of(filtered, Ticket::getCreated);
    }

    @Override
    protected CirrusItem emptyPlaceholder() {
        return createEmptyPlaceholder(PluginServices.locale().text("menus.empty.tickets"));
    }

    @Override
    protected CirrusItem mapItem(Ticket ticket) {
        LocaleManager locale = PluginServices.locale();

        Map<String, Object> vars = new HashMap<>();
        vars.put("id", ticket.getId());
        vars.put("player", ticket.getPlayerName() != null ? ticket.getPlayerName() : locale.text("general.unknown"));
        vars.put("title", ticket.getTitle() != null ? ticket.getTitle() : locale.text("menus.ticket_item.no_title"));
        vars.put("date", MenuItems.formatDate(ticket.getCreated()));
        vars.put("status", TicketStatusLabel.of(locale, ticket.getStatus()));

        List<ChatText> lore = locale.textLines("menus.ticket_item.lore", vars);
        ChatText title = locale.text("menus.ticket_item.title", vars);

        CirrusItemType itemType = ticket.isHasStaffResponse() ? CirrusItemType.WRITABLE_BOOK : CirrusItemType.BOOK;

        return CirrusItem.of(
                itemType,
                CirrusText.element(title),
                MenuItems.lore(lore)
        );
    }

    @Override
    protected void handleItemClick(Click click, Ticket ticket) {
        click.clickedMenu().close();

        platform.sendMessage(viewerUuid, BrowserLink.ticket(ticket.getId(), panelUrl.staffTicket(ticket.getId())));
    }

    @Override
    protected void registerActionHandlers() {
        super.registerActionHandlers();

        registerActionHandler("filter", this::handleFilter);
    }

    private void handleFilter(Click click) {
        TicketsMenu menu = new TicketsMenu(platform, httpClient, viewerUuid, viewerName, panelUrl, backAction,
                ReportRenderUtil.oppositeStatus(currentStatusFilter));
        MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), click.player(), menu::display);
    }
}
