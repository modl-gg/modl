package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.TicketsResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.StringUtil;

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

        return httpClient.getTicketsByIds(ticketIds).thenApply(response -> {
            List<TicketsResponse.Ticket> tickets = new ArrayList<>();
            if (response != null && response.isSuccess() && response.getTickets() != null) {
                tickets.addAll(response.getTickets());
            }
            return tickets;
        }).exceptionally(e -> new ArrayList<>());
    }

    public static CirrusItem mapTicket(TicketsResponse.Ticket ticket, Platform platform) {
        LocaleManager locale = PluginServices.locale();

        String unknown = locale.getUnknownWord();
        String ticketType = ticket.getCategory() != null ? ticket.getCategory() : (ticket.getType() != null ? ticket.getType() : unknown);
        if ("player".equalsIgnoreCase(ticketType)) ticketType = "gameplay";
        String subject = ticket.getSubject() != null ? ticket.getSubject() : locale.getMessage("menus.linked_ticket_item.no_subject");
        String formattedDate = ticket.getCreatedAt() != null ? MenuItems.formatDate(ticket.getCreatedAt()) : unknown;
        String playerName = ticket.getPlayerName() != null ? ticket.getPlayerName() : unknown;

        String rawContent = ticket.getFirstReplyContent() != null ? ticket.getFirstReplyContent() : "";
        rawContent = StringUtil.unescapeNewlines(rawContent);
        rawContent = rawContent
                .replace("```", "")
                .replace("**", "")
                .replace("__", "")
                .replace("~~", "")
                .replaceAll("`([^`]*)`", "$1")
                .replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1")
                .replaceAll("(?m)^#{1,6}\\s+", "")
                .replaceAll("(?m)^>\\s?", "");
        List<String> wrappedContent = new ArrayList<>();
        for (String paragraph : rawContent.split("\n"))
            if (paragraph.trim().isEmpty())
                wrappedContent.add("");
            else
                wrappedContent.addAll(MenuItems.wrapText(paragraph.trim(), 7));

        Map<String, String> vars = new HashMap<>();
        Map<String, String> playerText = new HashMap<>();
        vars.put("id", ticket.getId());
        vars.put("type", ticketType);
        if (ticket.getSubject() != null) {
            playerText.put("title", subject);
            playerText.put("subject", subject);
        } else {
            vars.put("title", subject);
            vars.put("subject", subject);
        }
        vars.put("status", TicketStatusLabel.of(locale, ticket.getStatus()));
        vars.put("date", formattedDate);
        if (ticket.getPlayerName() != null) playerText.put("player", playerName);
        else vars.put("player", playerName);

        String title = locale.getMessageWithPlayerText("menus.linked_ticket_item.title", vars, playerText);
        List<String> lore = new ArrayList<>(ReportRenderUtil.withMultiLinePlayerText(
                locale.getMessageList("menus.linked_ticket_item.lore", vars), playerText,
                ReportRenderUtil.CONTENT, wrappedContent));

        CirrusItemType itemType = getTicketItemType(ticketType);

        lore.add("");
        lore.add(locale.getMessage("menus.linked_ticket_item.click_to_view"));

        return CirrusItem.of(
                itemType,
                CirrusChatElement.ofLegacyText(title),
                MenuItems.lore(lore)
        );
    }

    public static void handleTicketClick(Click click, TicketsResponse.Ticket ticket, Platform platform, UUID viewerUuid) {
        click.clickedMenu().close();

        String ticketUrl = PluginServices.get().getPanelUrl().staffTicket(ticket.getId());
        platform.sendJsonMessage(viewerUuid, BrowserLink.ticketJson(ticket.getId(), ticketUrl));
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
