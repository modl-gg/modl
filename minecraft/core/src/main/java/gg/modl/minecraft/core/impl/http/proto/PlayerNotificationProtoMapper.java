package gg.modl.minecraft.core.impl.http.proto;

import com.google.protobuf.Struct;
import gg.modl.minecraft.api.http.response.PlayerNotifications;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class PlayerNotificationProtoMapper {
    private PlayerNotificationProtoMapper() {
    }

    public static SyncResponse.PlayerNotification fromProto(SyncPlayerNotification proto) {
        return new SyncResponse.PlayerNotification(
            proto.getId(),
            proto.getMessage(),
            proto.getType(),
            proto.hasTargetPlayerUuid() ? proto.getTargetPlayerUuid() : null,
            proto.hasData() ? ProtoConversions.structToMap(proto.getData()) : null,
            proto.hasTimestamp() ? proto.getTimestamp() : null);
    }

    static PlayerNotifications read(List<SyncPlayerNotification> typed, List<Struct> legacy) {
        List<SyncResponse.PlayerNotification> notifications = new ArrayList<>();
        if (!typed.isEmpty() || legacy.isEmpty()) {
            typed.forEach(notification -> notifications.add(fromProto(notification)));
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
        return new SyncResponse.PlayerNotification(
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
}
