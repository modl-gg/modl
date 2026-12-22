package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.http.response.PlayerNotificationType;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.api.http.response.TicketNotice;
import gg.modl.minecraft.api.http.response.WarningNotice;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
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

    public static SyncResponse.PlayerNotification toPlayerNotification(String id, String message, @Nullable String wireType,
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
