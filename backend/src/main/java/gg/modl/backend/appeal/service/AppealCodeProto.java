package gg.modl.backend.appeal.service;

import gg.modl.backend.appeal.data.AppealCode;
import gg.modl.proto.modl.v1.SyncAppealCode;

public final class AppealCodeProto {
    private AppealCodeProto() {
    }

    public static SyncAppealCode of(AppealCode code) {
        return SyncAppealCode.newBuilder()
            .setMinecraftUuid(code.playerUuid())
            .setPunishmentId(code.punishmentId())
            .setCode(code.code())
            .build();
    }
}
