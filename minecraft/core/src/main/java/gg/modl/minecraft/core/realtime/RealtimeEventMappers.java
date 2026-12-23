package gg.modl.minecraft.core.realtime;

import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.impl.http.proto.SyncProtoMapper;
import gg.modl.minecraft.core.service.sync.MuteChannelChange;
import gg.modl.proto.modl.v1.PlayerNotificationPushEvent;
import gg.modl.proto.modl.v1.PunishmentPushEvent;
import gg.modl.proto.modl.v1.Staff2faPushEvent;
import gg.modl.proto.modl.v1.StaffNotificationPushEvent;
import gg.modl.proto.modl.v1.SyncData;
import gg.modl.proto.modl.v1.SyncMuteChannels;

import java.util.ArrayList;
import java.util.List;

final class RealtimeEventMappers {

    private RealtimeEventMappers() {
    }

    static SyncResponse.SyncData fromPunishmentPush(PunishmentPushEvent event) {
        return toSyncData(SyncData.newBuilder()
            .addAllPendingPunishments(event.getPendingList())
            .addAllRecentlyModifiedPunishments(event.getModifiedList())
            .build());
    }

    static List<MuteChannelChange> muteChannelsOf(PunishmentPushEvent event) {
        List<MuteChannelChange> changes = new ArrayList<>(event.getMuteChannelsCount());
        for (SyncMuteChannels channels : event.getMuteChannelsList()) {
            changes.add(new MuteChannelChange(channels.getMinecraftUuid(), channels.getPunishmentId(),
                channels.getMutesChat(), channels.getMutesVoice()));
        }
        return changes;
    }

    static SyncResponse.SyncData fromPlayerNotificationPush(PlayerNotificationPushEvent event) {
        return toSyncData(SyncData.newBuilder()
            .addAllPlayerNotifications(event.getNotificationsList())
            .build());
    }

    static SyncResponse.SyncData fromStaffNotificationPush(StaffNotificationPushEvent event) {
        return toSyncData(SyncData.newBuilder()
            .addAllStaffNotifications(event.getNotificationsList())
            .build());
    }

    static SyncResponse.SyncData fromStaff2faPush(Staff2faPushEvent event) {
        return toSyncData(SyncData.newBuilder()
            .addAllStaff2FaVerifications(event.getVerificationsList())
            .build());
    }

    private static SyncResponse.SyncData toSyncData(SyncData data) {
        gg.modl.proto.modl.v1.SyncResponse response = gg.modl.proto.modl.v1.SyncResponse.newBuilder()
            .setData(data)
            .build();
        return SyncProtoMapper.toSyncResponse(response).getData();
    }
}
