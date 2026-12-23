package gg.modl.minecraft.core.support;

import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.impl.http.proto.PlayerNotificationProtoMapper;
import gg.modl.minecraft.core.impl.http.proto.ProtoConversions;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import org.jspecify.annotations.Nullable;

import java.util.Map;

public final class TestNotifications {
    private TestNotifications() {}

    public static SyncResponse.PlayerNotification player(String id, String message, String type,
                                                         @Nullable String targetPlayerUuid,
                                                         @Nullable Map<String, Object> data) {
        SyncPlayerNotification.Builder proto = SyncPlayerNotification.newBuilder()
                .setId(id).setMessage(message).setType(type).setTimestamp(1L);
        if (targetPlayerUuid != null) proto.setTargetPlayerUuid(targetPlayerUuid);
        if (data != null) proto.setData(ProtoConversions.mapToStruct(data));
        return PlayerNotificationProtoMapper.toPlayerNotification(proto.build());
    }
}
