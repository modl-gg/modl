package gg.modl.backend.replay.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.nullToEmpty;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.share.SharedReplay;
import gg.modl.proto.modl.v1.SharedReplayResponse;

final class ReplayShareProtoMapper {
    private ReplayShareProtoMapper() {
    }

    static SharedReplayResponse toShared(SharedReplay shared) {
        ReplayDocument replay = shared.replay();
        return SharedReplayResponse.newBuilder()
            .setTargetName(nullToEmpty(replay.getTargetName()))
            .setServerName(shared.serverName())
            .setMcVersion(nullToEmpty(replay.getMcVersion()))
            .setCreatedAt(toTimestamp(replay.getCreatedAt()))
            .setFormatVersion(replay.getFormatVersion() == null ? 0 : replay.getFormatVersion())
            .setFileSize(replay.getFileSize())
            .setFileUrl(shared.fileUrl())
            .build();
    }
}
