package gg.modl.backend.player.service;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalLong;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalString;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;

import gg.modl.backend.infrastructure.proto.ProtoMapperSupport;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
import gg.modl.proto.modl.v1.SyncPlayerNotification;

public final class PlayerNotificationProto {
    private PlayerNotificationProto() {
    }

    public static SyncPlayerNotification of(PlayerNotificationView notification) {
        SyncPlayerNotification.Builder builder = SyncPlayerNotification.newBuilder()
            .setId(stringValue(notification.id()))
            .setMessage(stringValue(notification.message()))
            .setType(stringValue(notification.type()));

        setOptionalString(builder::setTargetPlayerUuid, notification.targetPlayerUuid());
        setOptionalLong(builder::setTimestamp, notification.timestamp());
        if (notification.data() != null) {
            builder.setData(ProtoMapperSupport.legacyStruct(notification.data()));
        }
        return builder.build();
    }
}
