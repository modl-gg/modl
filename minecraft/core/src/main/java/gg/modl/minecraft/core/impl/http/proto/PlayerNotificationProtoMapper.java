package gg.modl.minecraft.core.impl.http.proto;

import com.google.protobuf.Struct;
import gg.modl.minecraft.api.http.response.PlayerNotificationType;
import gg.modl.minecraft.api.http.response.PlayerNotifications;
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
    private static final String ISSUER = "issuer", REASON = "reason", TICKET_ID = "ticketId", TICKET_URL = "ticketUrl";

    private PlayerNotificationProtoMapper() {
    }

    public static SyncResponse.PlayerNotification toPlayerNotification(SyncPlayerNotification proto) {
        return toPlayerNotification(
                proto.getId(),
                proto.getMessage(),
                proto.getType(),
                proto.hasTargetPlayerUuid() ? proto.getTargetPlayerUuid() : null,
                proto.hasData() ? ProtoConversions.structToMap(proto.getData()) : null,
                proto.hasTimestamp() ? proto.getTimestamp() : null);
    }

    private static SyncResponse.PlayerNotification toPlayerNotification(String id, String message, @Nullable String wireType,
                                                                       @Nullable String targetPlayerUuid,
                                                                       @Nullable Map<String, Object> data,
                                                                       @Nullable Long timestamp) {
        Map<String, Object> fields = data != null ? data : Collections.<String, Object>emptyMap();
        PlayerNotificationType type = PlayerNotificationType.fromWire(wireType);
        WarningNotice warning = type == PlayerNotificationType.PLAYER_WARNING ? warning(fields) : null;
        TicketNotice ticket = isTicket(type) ? ticket(fields) : null;
        if (type == PlayerNotificationType.PLAYER_WARNING && warning == null) type = PlayerNotificationType.NOTICE;
        return new SyncResponse.PlayerNotification(id, message, type, targetPlayerUuid, warning, ticket, timestamp);
    }

    static PlayerNotifications read(List<SyncPlayerNotification> typed, List<Struct> legacy) {
        List<SyncResponse.PlayerNotification> notifications = new ArrayList<>();
        if (!typed.isEmpty() || legacy.isEmpty()) {
            typed.forEach(notification -> notifications.add(toPlayerNotification(notification)));
            return new PlayerNotifications(notifications, 0);
        }
        int unreadable = 0;
        for (Struct struct : legacy) {
            SyncResponse.PlayerNotification notification = fromLegacy(ProtoConversions.structToMap(struct));
            if (notification == null) {
                unreadable++;
            } else {
                notifications.add(notification);
            }
        }
        return new PlayerNotifications(notifications, unreadable);
    }

    private static SyncResponse.@Nullable PlayerNotification fromLegacy(Map<String, Object> fields) {
        Object id = fields.get("id");
        Object message = fields.get("message");
        Object type = fields.get("type");
        if (!(id instanceof String) || !(message instanceof String) || !(type instanceof String)) {
            return null;
        }
        Object target = fields.get("targetPlayerUuid");
        Object sentAt = fields.get("timestamp");
        return toPlayerNotification(
            (String) id,
            (String) message,
            (String) type,
            target instanceof String ? (String) target : null,
            nestedMap(fields.get("data")),
            sentAt instanceof Number ? ((Number) sentAt).longValue() : null);
    }

    private static @Nullable Map<String, Object> nestedMap(@Nullable Object value) {
        if (!(value instanceof Map)) {
            return null;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> nested = (Map<String, Object>) value;
        return nested;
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
        return ticketId == null || ticketId.isEmpty() ? null : new TicketNotice(ticketId, text(fields, TICKET_URL));
    }

    private static @Nullable String text(Map<String, Object> fields, String key) {
        Object value = fields.get(key);
        return value instanceof String ? (String) value : null;
    }
}
