package gg.modl.backend.webhook;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.webhook.settings.WebhookSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DiscordWebhookDelivery {
    static final int MAX_EMBEDS_PER_MESSAGE = 10;
    static final int MAX_ITEMS_PER_MESSAGE = MAX_EMBEDS_PER_MESSAGE - 1;
    private static final int SUMMARY_RESERVE = 300;
    private static final int ITEMS_BUDGET = DiscordEmbedLimits.TOTAL - SUMMARY_RESERVE;
    private static final int TEST_COLOR = DiscordEmbed.DEFAULT_COLOR;
    private static final int SUMMARY_COLOR = 0xF39C12;
    private static final int AUTOMOD_COLOR = 0x9B59B6;
    public static final String AUTOMOD_TITLE = "title";
    public static final String AUTOMOD_DESCRIPTION = "description";
    private static final String PANEL_URL = "panelUrl";
    private static final String TICKET_URL = "ticketUrl";
    private static final String PLAYER_URL = "playerUrl";
    private static final String AUDIT_URL = "auditUrl";
    private static final Set<String> LINKS = Set.of(PANEL_URL, TICKET_URL, PLAYER_URL, AUDIT_URL);

    private final DiscordWebhookClient client;
    private final PublicUrls publicUrls;

    public boolean delivers(WebhookSettings settings, WebhookEvent event) {
        if (!settings.isEnabled() || settings.getDiscordWebhookUrl() == null || settings.getDiscordWebhookUrl().isBlank()) {
            return false;
        }
        WebhookSettings.NotificationSettings notifications = settings.getNotifications();
        return switch (event) {
            case NEW_TICKETS -> notifications != null && notifications.isNewTickets();
            case NEW_PUNISHMENTS -> notifications != null && notifications.isNewPunishments();
            case AUDIT_LOGS -> notifications != null && notifications.isAuditLogs();
            case AUTOMOD, TEST -> true;
        };
    }

    public boolean test(WebhookSettings settings) {
        return client.send(settings, WebhookEvent.TEST, List.of(DiscordEmbed.plain("Webhook Test",
            "This is a test message from modl to check that your webhook works.", TEST_COLOR)), false).isEmpty();
    }

    Optional<WebhookFailureReason> send(WebhookSettings settings, WebhookMessage message) {
        List<DiscordEmbed> embeds = new ArrayList<>();
        WebhookEvent leading = null;
        boolean mentionAdmins = false;
        int room = ITEMS_BUDGET;
        int itemsLeft = message.items().size();
        for (PendingWebhook item : message.items()) {
            DiscordEmbed embed = embedFor(settings, item, room / itemsLeft);
            itemsLeft--;
            if (embed == null) {
                continue;
            }
            embeds.add(embed);
            room -= embed.length();
            leading = leading == null ? item.event() : leading;
            mentionAdmins |= item.event().mentionsAdmins();
        }
        if (!message.notSent().isEmpty()) {
            embeds.add(summaryOf(message.notSent()));
            leading = leading == null ? message.notSent().keySet().iterator().next() : leading;
        }
        return leading == null ? Optional.empty() : client.send(settings, leading, embeds, mentionAdmins);
    }

    private DiscordEmbed summaryOf(Map<WebhookEvent, Integer> notSent) {
        String counts = notSent.entrySet().stream()
            .map(entry -> entry.getKey().countedAs(entry.getValue()))
            .collect(Collectors.joining(", "));
        return DiscordEmbed.plain("More events", "Not sent: " + counts + ". See " + publicUrls.panel(), SUMMARY_COLOR);
    }

    private @Nullable DiscordEmbed embedFor(WebhookSettings settings, PendingWebhook item, int budget) {
        if (item.event() == WebhookEvent.AUTOMOD) {
            return DiscordEmbed.withLink(item.variables().getOrDefault(AUTOMOD_TITLE, ""),
                item.variables().getOrDefault(AUTOMOD_DESCRIPTION, ""), publicUrls.panel(), AUTOMOD_COLOR, budget);
        }
        WebhookSettings.EmbedTemplate template = templateFor(settings, item.event());
        return template == null ? null
            : DiscordEmbed.fromTemplate(template, withLinks(item.event(), item.variables()), LINKS, budget);
    }

    private static WebhookSettings.@Nullable EmbedTemplate templateFor(WebhookSettings settings, WebhookEvent event) {
        WebhookSettings.EmbedTemplates templates = settings.getEmbedTemplates();
        if (templates == null) {
            return null;
        }
        return switch (event) {
            case NEW_TICKETS -> templates.getNewTickets();
            case NEW_PUNISHMENTS -> templates.getNewPunishments();
            case AUDIT_LOGS -> templates.getAuditLogs();
            case AUTOMOD, TEST -> null;
        };
    }

    private Map<String, String> withLinks(WebhookEvent event, Map<String, String> variables) {
        Map<String, String> linked = new HashMap<>();
        variables.forEach((name, value) -> linked.put(name, DiscordMarkdown.escape(value)));
        linked.put(PANEL_URL, publicUrls.panel());
        switch (event) {
            case NEW_TICKETS -> linked.put(TICKET_URL, linkOr(variables.get("id"), publicUrls::staffTicket));
            case NEW_PUNISHMENTS -> linked.put(PLAYER_URL, linkOr(variables.get("playerUuid"), publicUrls::playerProfile));
            case AUDIT_LOGS -> linked.put(AUDIT_URL, publicUrls.staffAuditLog());
            case AUTOMOD, TEST -> { }
        }
        return linked;
    }

    private String linkOr(@Nullable String id, Function<String, String> link) {
        return id == null || id.isBlank() ? publicUrls.panel() : link.apply(id);
    }
}
