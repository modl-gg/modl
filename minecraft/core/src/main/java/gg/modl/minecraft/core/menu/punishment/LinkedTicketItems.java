package gg.modl.minecraft.core.menu.punishment;

import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.model.Click;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.TicketsResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.menu.item.BrowserLink;
import gg.modl.minecraft.core.menu.item.CirrusText;
import gg.modl.minecraft.core.menu.item.ContentLore;
import gg.modl.minecraft.core.menu.item.MenuItems;
import gg.modl.minecraft.core.menu.report.ReportRenderUtil;
import gg.modl.minecraft.core.menu.report.TicketStatusLabel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;


public final class LinkedTicketItems {
    private LinkedTicketItems() {}

    public static CompletableFuture<List<TicketsResponse.Ticket>> loadTickets(ModlHttpClient httpClient, List<String> ticketIds) {
        if (ticketIds == null || ticketIds.isEmpty()) return CompletableFuture.completedFuture(new ArrayList<>());

        return httpClient.getTicketsByIds(ticketIds).thenApply(LinkedTicketItems::loadedTickets);
    }

    public static List<TicketsResponse.Ticket> loadedTickets(TicketsResponse response) {
        if (!response.isSuccess() || response.getTickets() == null) {
            throw new IllegalStateException("The tickets could not be loaded: status " + response.getStatus());
        }
        return response.getTickets();
    }

    public static CirrusItem mapTicket(TicketsResponse.Ticket ticket) {
        LocaleManager locale = PluginServices.locale();

        String ticketType = ticket.getCategory() != null ? ticket.getCategory() : ticket.getType();
        if ("player".equalsIgnoreCase(ticketType)) ticketType = ReportRenderUtil.GAMEPLAY_REPORT_TYPE;
        ChatText unknown = locale.text("general.unknown");
        Object subject = ticket.getSubject() != null ? ticket.getSubject() : locale.text("menus.linked_ticket_item.no_subject");
        Object formattedDate = ticket.getCreatedAt() != null ? MenuItems.formatDate(ticket.getCreatedAt()) : unknown;
        Object playerName = ticket.getPlayerName() != null ? ticket.getPlayerName() : unknown;

        Map<String, Object> vars = new HashMap<>();
        vars.put("id", ticket.getId());
        vars.put("type", ReportRenderUtil.reportTypeLabel(locale, ticketType));
        vars.put("title", subject);
        vars.put("subject", subject);
        vars.put("status", TicketStatusLabel.of(locale, ticket.getStatus()));
        vars.put("date", formattedDate);
        vars.put("player", playerName);

        ChatText title = locale.text("menus.linked_ticket_item.title", vars);
        List<ChatText> lore = ReportRenderUtil.withLinePerValue(
                locale.textLines("menus.linked_ticket_item.lore", vars), ReportRenderUtil.CONTENT,
                ContentLore.of(ticket.getFirstReplyContent(), locale));

        CirrusItemType itemType = getTicketItemType(ticketType);

        lore.add(ChatText.empty());
        lore.add(locale.text("menus.linked_ticket_item.click_to_view"));

        return CirrusItem.of(
                itemType,
                CirrusText.element(title),
                MenuItems.lore(lore)
        );
    }

    public static void handleTicketClick(Click click, TicketsResponse.Ticket ticket, Platform platform, UUID viewerUuid) {
        click.clickedMenu().close();

        String ticketUrl = PluginServices.get().getPanelUrl().staffTicket(ticket.getId());
        platform.sendMessage(viewerUuid, BrowserLink.ticket(ticket.getId(), ticketUrl));
    }

    public static CirrusItemType getTicketItemType(String type) {
        if (type == null) return CirrusItemType.PAPER;
        String lower = type.toLowerCase(Locale.ROOT);
        if ("gameplay".equals(lower)) return CirrusItemType.DIAMOND_SWORD;
        if ("chat".equals(lower)) return CirrusItemType.PAPER;
        if ("support".equals(lower)) return CirrusItemType.BOOK;
        if ("appeal".equals(lower)) return CirrusItemType.GOLDEN_APPLE;
        if ("bug".equals(lower)) return CirrusItemType.WRITABLE_BOOK;
        return CirrusItemType.PAPER;
    }
}
