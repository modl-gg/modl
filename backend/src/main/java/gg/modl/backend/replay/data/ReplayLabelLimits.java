package gg.modl.backend.replay.data;

import com.google.protobuf.Descriptors.Descriptor;
import gg.modl.backend.infrastructure.proto.ProtoFieldRules;
import gg.modl.proto.modl.v1.SubmitReplayLabelsRequest;

public final class ReplayLabelLimits {
    private static final Descriptor REQUEST = SubmitReplayLabelsRequest.getDescriptor();
    private static final Descriptor LABEL = SubmitReplayLabelsRequest.ReplayLabel.getDescriptor();
    private static final Descriptor CHEAT = SubmitReplayLabelsRequest.ReplayLabel.CheatDetail.getDescriptor();
    private static final Descriptor RANGE = SubmitReplayLabelsRequest.ReplayLabel.TimeRange.getDescriptor();

    public static final int MAX_PLAYERS = ProtoFieldRules.maxItems(REQUEST, "players");
    public static final int UUID_MAX_LENGTH = ProtoFieldRules.maxLength(LABEL, "uuid");
    public static final int PLAYER_NAME_MAX_LENGTH = ProtoFieldRules.maxLength(LABEL, "player_name");
    public static final int VERDICT_MAX_LENGTH = ProtoFieldRules.maxLength(LABEL, "verdict");
    public static final int MIN_CONFIDENCE = ProtoFieldRules.minInt32(LABEL, "confidence");
    public static final int MAX_CONFIDENCE = ProtoFieldRules.maxInt32(LABEL, "confidence");
    public static final int MAX_CHEATS = ProtoFieldRules.maxItems(LABEL, "cheats");
    public static final int NOTES_MAX_LENGTH = ProtoFieldRules.maxLength(LABEL, "notes");
    public static final int CHEAT_TYPE_MAX_LENGTH = ProtoFieldRules.maxLength(CHEAT, "type");
    public static final int MAX_TIME_RANGES = ProtoFieldRules.maxItems(CHEAT, "time_ranges");
    public static final long MAX_TIME_RANGE_MS = ProtoFieldRules.maxInt64(RANGE, "end_ms");

    private ReplayLabelLimits() {
    }
}
