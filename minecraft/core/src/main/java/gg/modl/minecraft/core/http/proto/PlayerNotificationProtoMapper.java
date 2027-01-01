package gg.modl.minecraft.core.http.proto;

import gg.modl.minecraft.api.http.response.PlayerNotificationType;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.api.http.response.TicketNotice;
import gg.modl.minecraft.api.http.response.WarningNotice;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class PlayerNotificationProtoMapper {
    private static final String ISSUER = "issuer", REASON = "reason", TICKET_ID = "ticketId", TICKET_URL = "ticketUrl",
            REPLY_AUTHOR = "replyAuthor", COUNT = "count";

    private PlayerNotificationProtoMapper() {
    }

    static List<SyncResponse.PlayerNotification> toPlayerNotifications(List<SyncPlayerNotification> protos) {
        List<SyncResponse.PlayerNotification> notifications = new ArrayList<>(protos.size());
        for (SyncPlayerNotification proto : protos) notifications.add(toPlayerNotification(proto));
        return notifications;
    }

    public static SyncResponse.PlayerNotification toPlayerNotification(SyncPlayerNotification proto) {
        Map<String, Object> fields = proto.hasData()
                ? ProtoConversions.structToMap(proto.getData()) : Collections.<String, Object>emptyMap();
        PlayerNotificationType type = PlayerNotificationType.fromWire(proto.getType());
        WarningNotice warning = type == PlayerNotificationType.PLAYER_WARNING ? warning(fields) : null;
        Integer moreWarnings = type == PlayerNotificationType.MORE_WARNINGS ? count(fields) : null;
        TicketNotice ticket = isTicket(type) ? ticket(fields) : null;
        if (type == PlayerNotificationType.PLAYER_WARNING && warning == null) type = PlayerNotificationType.NOTICE;
        return new SyncResponse.PlayerNotification(
                proto.getId(),
                proto.getMessage(),
                type,
                proto.hasTargetPlayerUuid() ? proto.getTargetPlayerUuid() : null,
                warning,
                moreWarnings,
                ticket,
                proto.hasTimestamp() ? proto.getTimestamp() : null);
    }

    private static boolean isTicket(PlayerNotificationType type) {
        return type == PlayerNotificationType.TICKET_REPLY || type == PlayerNotificationType.TICKET_CLOSED;
    }

    private static @Nullable WarningNotice warning(Map<String, Object> fields) {
        String issuer = text(fields, ISSUER);
        String reason = text(fields, REASON);
        return issuer == null || issuer.isEmpty() || reason == null ? null : new WarningNotice(issuer, reason);
    }

    private static @Nullable TicketNotice ticket(Map<String, Object> fields) {
        String ticketId = text(fields, TICKET_ID);
        if (ticketId == null || ticketId.isEmpty()) return null;
        String replyAuthor = text(fields, REPLY_AUTHOR);
        return new TicketNotice(ticketId, text(fields, TICKET_URL),
                replyAuthor == null || replyAuthor.trim().isEmpty() ? null : replyAuthor);
    }

    private static @Nullable Integer count(Map<String, Object> fields) {
        Object value = fields.get(COUNT);
        return value instanceof Number ? ((Number) value).intValue() : null;
    }

    private static @Nullable String text(Map<String, Object> fields, String key) {
        Object value = fields.get(key);
        return value instanceof String ? (String) value : null;
    }
}
