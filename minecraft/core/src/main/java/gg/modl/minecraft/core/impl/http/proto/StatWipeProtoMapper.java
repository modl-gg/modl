package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.proto.modl.v1.PendingStatWipe;
import gg.modl.proto.modl.v1.SyncPendingStatWipe;

public final class StatWipeProtoMapper {
    private StatWipeProtoMapper() {
    }

    public static SyncResponse.PendingStatWipe fromLogin(PendingStatWipe proto) {
        return of(proto.getMinecraftUuid(), proto.getUsername(), proto.getPunishmentId());
    }

    public static SyncResponse.PendingStatWipe fromNetwork(SyncPendingStatWipe proto) {
        return of(proto.getMinecraftUuid(), proto.getUsername(), proto.getPunishmentId());
    }

    private static SyncResponse.PendingStatWipe of(String minecraftUuid, String username, String punishmentId) {
        return new SyncResponse.PendingStatWipe(minecraftUuid, username, punishmentId);
    }
}
