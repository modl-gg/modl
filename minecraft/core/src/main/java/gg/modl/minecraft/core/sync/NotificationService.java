package gg.modl.minecraft.core.sync;

import gg.modl.minecraft.core.connection.HttpUrl;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.PlayerNames;
import gg.modl.minecraft.api.TextCut;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.NotificationAcknowledgeRequest;
import gg.modl.minecraft.api.http.response.PlayerNotificationType;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.api.http.response.TicketNotice;
import gg.modl.minecraft.api.http.response.WarningNotice;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.StaffAudience;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.staff.StaffAudiences;
import gg.modl.minecraft.core.staff.StaffNoticeType;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.RecentIds;
import gg.modl.minecraft.core.util.Scheduling;
import gg.modl.minecraft.core.util.Uuids;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

class NotificationService {
    private static final int MAX_HOVER_TEXT_LENGTH = 200;
    static final long NOTIFICATION_INITIAL_DELAY_MS = 2000;
    private static final long NOTIFICATION_INTER_DELAY_MS = 1500;
    private static final int MAX_ACK_BATCH_SIZE = 100;
    private static final int ANNOUNCED_STAFF_NOTIFICATION_CAPACITY = 512;
    private static final int SHOWN_TO_PLAYERS_CAPACITY = 1024;

    private final Platform platform;
    private final HttpClientHolder httpClientHolder;
    private final Cache cache;
    private final PluginLogger logger;
    private final LocaleManager localeManager;
    private final PanelUrl panelUrl;
    private final StaffAudiences staffAudiences;
    private final StaffNoticeText staffNoticeText;
    private final @Nullable String targetCommand;
    private final boolean debugMode;
    private final RecentIds announcedStaffNotifications = new RecentIds(ANNOUNCED_STAFF_NOTIFICATION_CAPACITY);
    private final RecentIds shownToPlayers = new RecentIds(SHOWN_TO_PLAYERS_CAPACITY);

    @Setter private volatile @Nullable ScheduledExecutorService executor;

    NotificationService(Platform platform, HttpClientHolder httpClientHolder, Cache cache,
                        PluginLogger logger, LocaleManager localeManager, PanelUrl panelUrl, StaffAudiences staffAudiences,
                        @Nullable String targetCommand, boolean debugMode) {
        this.platform = platform;
        this.httpClientHolder = httpClientHolder;
        this.cache = cache;
        this.logger = logger;
        this.localeManager = localeManager;
        this.panelUrl = panelUrl;
        this.staffAudiences = staffAudiences;
        this.staffNoticeText = new StaffNoticeText(localeManager);
        this.targetCommand = targetCommand;
        this.debugMode = debugMode;
    }

    void processStaffNotification(SyncResponse.StaffNotification notification) {
        if (!announcedStaffNotifications.markIfNew(notification.getId())) {
            if (debugMode) logger.info("Suppressed repeated staff notification " + notification.getId());
            return;
        }
        StaffNoticeType type = StaffNoticeType.fromWire(notification.getType());
        if (type == null) {
            if (debugMode) logger.info("Dropped staff notification " + notification.getId() + " of unknown type " + notification.getType());
            return;
        }
        StaffAudience audience = type.audienceIn(staffAudiences);
        try {
            ChatText text = staffNoticeText.of(type, notification);
            Map<String, Object> data = notification.getData();
            if (type == StaffNoticeType.TICKET_CREATED && data != null) text = withTicketActions(text, data);
            platform.staffBroadcast(text, audience);
            if (debugMode) logger.info("Processed staff notification: " + notification.getMessage());
        } catch (Exception e) {
            logger.warning("Error processing staff notification: " + e.getMessage());
        }
    }

    private ChatText withTicketActions(ChatText text, Map<String, Object> data) {
        String ticketUrl = staffTicketUrl(data);
        String subject = StaffNoticeText.field(data, StaffNoticeText.SUBJECT);
        String firstReply = StaffNoticeText.field(data, StaffNoticeText.FIRST_REPLY);
        String ticketType = StaffNoticeText.field(data, StaffNoticeText.TICKET_TYPE);
        String reportedPlayer = StaffNoticeText.field(data, StaffNoticeText.REPORTED_PLAYER);

        List<ChatText> hoverParagraphs = ticketHoverParagraphs(subject, firstReply);
        boolean targetable = targetCommand != null
                && StaffNoticeText.GAMEPLAY_REPORT_TYPE.equals(ticketType)
                && PlayerNames.isValid(reportedPlayer);
        if (targetable) hoverParagraphs.add(localeManager.text("staff_notifications.click_to_target", mapOf("player", reportedPlayer)));
        ChatText hover = ChatText.joinLines(withBlankLinesBetween(hoverParagraphs));

        return text.withHover(hover)
                .onClick(targetable ? TextClick.runCommand("/" + targetCommand + " " + reportedPlayer) : TextClick.openUrl(ticketUrl));
    }

    void processPlayerNotifications(List<SyncResponse.PlayerNotification> notifications) {
        Map<UUID, List<String>> delivered = new LinkedHashMap<>();
        for (SyncResponse.PlayerNotification notification : notifications) {
            UUID playerUuid = deliverToTarget(notification);
            if (playerUuid != null) {
                delivered.computeIfAbsent(playerUuid, player -> new ArrayList<>()).add(notification.getId());
            }
        }
        delivered.forEach(this::acknowledgeNotifications);
    }

    private @Nullable UUID deliverToTarget(SyncResponse.PlayerNotification notification) {
        try {
            if (debugMode)
                logger.info("Processing notification " + notification.getId() + " (type: " + notification.getType() + "): " + notification.getMessage());

            String targetPlayerUuid = notification.getTargetPlayerUuid();
            if (targetPlayerUuid == null || targetPlayerUuid.isEmpty()) {
                if (debugMode) logger.info("Dropped player notification " + notification.getId() + " with empty target");
                return null;
            }

            UUID playerUuid = Uuids.parse(targetPlayerUuid);
            if (playerUuid == null) {
                logger.warning("Invalid UUID format in notification: " + targetPlayerUuid);
                return null;
            }

            return deliverIfOnline(playerUuid, notification) ? playerUuid : null;
        } catch (Exception e) {
            logger.severe("Error processing player notification: " + e.getMessage());
            return null;
        }
    }

    private boolean deliverIfOnline(UUID playerUuid, SyncResponse.PlayerNotification notification) {
        AbstractPlayer player = platform.getAbstractPlayer(playerUuid);
        if (player == null || !player.isOnline()) {
            if (debugMode) logger.info("Player " + playerUuid + " is offline, notification " + notification.getId() + " deferred");
            return false;
        }

        deliver(playerUuid, notification);
        if (debugMode) logger.info("Delivered notification " + notification.getId() + " to " + player.getName());
        return true;
    }

    private void deliver(UUID playerUuid, SyncResponse.PlayerNotification notification) {
        ChatText text = render(notification);
        if (!shownToPlayers.markIfNew(playerUuid + ":" + notification.getId())) {
            if (debugMode) logger.info("Notification " + notification.getId() + " was already shown to " + playerUuid);
            return;
        }
        if (debugMode) logger.info("Sending notification: " + text.plainText());
        platform.runOnMainThread(() -> platform.sendMessage(playerUuid, text));
    }

    private ChatText render(SyncResponse.PlayerNotification notification) {
        switch (notification.getType()) {
            case PLAYER_WARNING:
                return warningText(notification);
            case MORE_WARNINGS:
                return moreWarningsText(notification);
            case TICKET_REPLY:
            case TICKET_CLOSED:
                return ticketText(notification);
            case NOTICE:
                return noticeText(notification);
        }
        return noticeText(notification);
    }

    private ChatText warningText(SyncResponse.PlayerNotification notification) {
        WarningNotice warning = notification.getWarning();
        if (warning == null) return noticeText(notification);
        return localeManager.text("warn.player_message", mapOf("issuer", warning.getIssuer(), "reason", warning.getReason()));
    }

    private ChatText moreWarningsText(SyncResponse.PlayerNotification notification) {
        Integer count = notification.getMoreWarnings();
        if (count == null) return noticeText(notification);
        return localeManager.text("warn.more_waiting", mapOf("count", String.valueOf(count)));
    }

    private ChatText ticketText(SyncResponse.PlayerNotification notification) {
        TicketNotice ticket = notification.getTicket();
        String ticketUrl = ticket == null ? null : playerTicketUrl(ticket);
        ChatText sentence = ticketSentence(notification, ticket);
        if (ticket == null || ticketUrl == null) {
            return localeManager.text("notification.ticket_reply", mapOf("message", sentence));
        }
        return buildClickableTicketText(sentence, ticketUrl, ticket.getTicketId());
    }

    private ChatText ticketSentence(SyncResponse.PlayerNotification notification, @Nullable TicketNotice ticket) {
        if (ticket != null) {
            String author = ticket.getReplyAuthor();
            if (notification.getType() == PlayerNotificationType.TICKET_CLOSED) {
                return localeManager.text("notification.ticket_closed", mapOf("ticketId", ticket.getTicketId()));
            }
            if (author != null) {
                return localeManager.text("notification.ticket_replied",
                        mapOf("author", author, "ticketId", ticket.getTicketId()));
            }
        }
        return ChatText.value(notification.getMessage());
    }

    private ChatText noticeText(SyncResponse.PlayerNotification notification) {
        return localeManager.text("notification.notice", mapOf("message", ChatText.value(notification.getMessage())));
    }

    void deliverPendingNotifications(UUID playerUuid) {
        try {
            CachedProfile profile = cache.getPlayerProfile(playerUuid);
            if (profile == null) return;

            List<CachedProfile.PendingNotification> pending = profile.getPendingNotifications();
            pending.removeIf(CachedProfile.PendingNotification::isExpired);
            if (pending.isEmpty()) return;

            List<CachedProfile.PendingNotification> toProcess = new ArrayList<>(pending);
            if (debugMode) logger.info("Delivering " + toProcess.size() + " pending notifications to " + playerUuid);

            List<String> deliveredIds = new ArrayList<>();
            List<String> expiredIds = new ArrayList<>();
            deliverNotificationsWithDelay(playerUuid, toProcess, deliveredIds, expiredIds);
        } catch (Exception e) {
            logger.severe("Error delivering pending notifications: " + e.getMessage());
        }
    }

    private void deliverNotificationsWithDelay(UUID playerUuid, List<CachedProfile.PendingNotification> notifications,
                                             List<String> deliveredIds, List<String> expiredIds) {
        ScheduledExecutorService scheduler = executor;
        if (notifications.isEmpty() || scheduler == null) return;
        Scheduling.after(scheduler, () ->
            platform.runOnMainThread(() ->
                deliverNotificationAtIndex(scheduler, playerUuid, notifications, 0, deliveredIds, expiredIds)),
            NOTIFICATION_INITIAL_DELAY_MS, TimeUnit.MILLISECONDS, logger);
    }

    private void deliverNotificationAtIndex(ScheduledExecutorService scheduler, UUID playerUuid,
                                            List<CachedProfile.PendingNotification> notifications, int index,
                                            List<String> deliveredIds, List<String> expiredIds) {
        if (index >= notifications.size()) {
            finalizePendingNotificationDelivery(playerUuid, deliveredIds, expiredIds);
            return;
        }

        CachedProfile.PendingNotification pending = notifications.get(index);
        try {
            if (pending.isExpired()) {
                expiredIds.add(pending.getId());
            } else {
                AbstractPlayer player = platform.getAbstractPlayer(playerUuid);
                if (player == null || !player.isOnline()) {
                    if (debugMode) logger.info("Player " + playerUuid + " disconnected during notification delivery");
                    finalizePendingNotificationDelivery(playerUuid, deliveredIds, expiredIds);
                    return;
                }
                deliver(playerUuid, pending.getNotification());
                deliveredIds.add(pending.getId());
                if (debugMode) logger.info("Delivered pending notification " + pending.getId() + " to " + playerUuid);
            }
        } catch (Exception e) {
            logger.warning("Error delivering pending notification " + pending.getId() + ": " + e.getMessage());
        }

        Scheduling.after(scheduler, () ->
            platform.runOnMainThread(() ->
                deliverNotificationAtIndex(scheduler, playerUuid, notifications, index + 1, deliveredIds, expiredIds)),
            NOTIFICATION_INTER_DELAY_MS, TimeUnit.MILLISECONDS, logger);
    }

    private void finalizePendingNotificationDelivery(UUID playerUuid, List<String> deliveredIds, List<String> expiredIds) {
        try {
            CachedProfile profile = cache.getPlayerProfile(playerUuid);
            if (profile != null) {
                for (String id : expiredIds) profile.removeNotification(id);
                for (String id : deliveredIds) profile.removeNotification(id);
            }
            if (!deliveredIds.isEmpty()) acknowledgeNotifications(playerUuid, deliveredIds);
            if (debugMode) logger.info("Notification delivery complete for " + playerUuid + ". Delivered: " + deliveredIds.size() + ", Expired: " + expiredIds.size());
        } catch (Exception e) {
            logger.severe("Error finalizing pending notification delivery: " + e.getMessage());
        }
    }

    private void acknowledgeNotifications(UUID playerUuid, List<String> notificationIds) {
        if (notificationIds == null || notificationIds.isEmpty()) return;
        if (notificationIds.size() <= MAX_ACK_BATCH_SIZE) {
            sendAcknowledgeBatch(playerUuid, notificationIds);
            return;
        }
        for (int i = 0; i < notificationIds.size(); i += MAX_ACK_BATCH_SIZE) {
            List<String> batch = new ArrayList<>(notificationIds.subList(i,
                    Math.min(i + MAX_ACK_BATCH_SIZE, notificationIds.size())));
            sendAcknowledgeBatch(playerUuid, batch);
        }
    }

    private void sendAcknowledgeBatch(UUID playerUuid, List<String> batch) {
        try {
            NotificationAcknowledgeRequest request = new NotificationAcknowledgeRequest(
                    playerUuid.toString(), Instant.now().toString(), batch);

            httpClientHolder.getClient().acknowledgeNotifications(request)
                    .thenAccept(response -> {
                        if (debugMode) logger.info("Acknowledged " + batch.size() + " notifications for " + playerUuid);
                    })
                    .exceptionally(throwable -> {
                        Throwable cause = throwable.getCause();
                        if (cause instanceof PanelUnavailableException) {
                            logger.warning("Failed to acknowledge notifications for " + playerUuid + ": Panel temporarily unavailable");
                        } else {
                            logger.warning("Failed to acknowledge notifications for " + playerUuid + ": " + throwable.getMessage());
                        }
                        return null;
                    });
        } catch (Exception e) {
            logger.severe("Error acknowledging notifications: " + e.getMessage());
        }
    }

    private ChatText buildClickableTicketText(ChatText sentence, String ticketUrl, String ticketId) {
        return localeManager.text("notification.ticket_prefix").colored(NamedColor.GOLD)
                .append(sentence.append(ChatText.literal(" ")).colored(NamedColor.WHITE))
                .append(localeManager.text("messages.click_to_view")
                        .colored(NamedColor.AQUA)
                        .decorated(Decoration.UNDERLINED)
                        .onClick(TextClick.openUrl(ticketUrl))
                        .withHover(localeManager.text("messages.click_to_view_hover", mapOf("ticketId", ticketId))));
    }

    private static List<ChatText> ticketHoverParagraphs(String subject, String firstReply) {
        List<ChatText> paragraphs = new ArrayList<>();
        if (!subject.isEmpty()) paragraphs.add(ChatText.valueLines(subject));
        if (!firstReply.isEmpty()) paragraphs.add(ChatText.valueLines(TextCut.cutWithEllipsis(firstReply, MAX_HOVER_TEXT_LENGTH)));
        return paragraphs;
    }

    private static List<ChatText> withBlankLinesBetween(List<ChatText> paragraphs) {
        List<ChatText> lines = new ArrayList<>();
        for (ChatText paragraph : paragraphs) {
            if (!lines.isEmpty()) lines.add(ChatText.empty());
            lines.add(paragraph);
        }
        return lines;
    }

    private String staffTicketUrl(Map<String, Object> data) {
        String ticketId = StaffNoticeText.field(data, StaffNoticeText.TICKET_ID);
        return ticketId.isEmpty() ? panelUrl.get() : panelUrl.staffTicket(ticketId);
    }

    static @Nullable String playerTicketUrl(TicketNotice ticket) {
        String ticketUrl = ticket.getTicketUrl();
        return ticketUrl != null && HttpUrl.isAbsolute(ticketUrl) ? ticketUrl : null;
    }

}
