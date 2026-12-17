package gg.modl.minecraft.core.feature;

import gg.modl.minecraft.replay.settings.ReplayAnticheatName;
import gg.modl.minecraft.replay.settings.ReplayNumberSetting;
import gg.modl.proto.modl.v1.ReplaySettings;
import lombok.Value;

@Value
public class FeatureSettings {
    private static final long MEBIBYTE = 1024L * 1024L;
    private static final int HEAP_SHARE_DIVISOR = 4;
    public static final FeatureSettings NONE = new FeatureSettings(false, false, false, false,
            ReplayNumberSetting.WINDOW_SECONDS.defaultValue(), ReplayNumberSetting.RADIUS_BLOCKS.defaultValue(),
            ReplayNumberSetting.MEMORY_BUDGET_MB.defaultValue(), ReplayAnticheatName.DEFAULT);

    boolean replaysEnabled;
    boolean recordEveryPlayer;
    boolean recordOnAnticheatFlag;
    boolean anticheatIntegration;
    int windowSeconds;
    int radiusBlocks;
    int memoryBudgetMb;
    String anticheatName;

    public static FeatureSettings fromProto(ReplaySettings replays) {
        return new FeatureSettings(replays.getEnabled(), replays.getRecordEveryPlayer(), replays.getRecordOnAnticheatFlag(),
                replays.getAnticheatIntegration(),
                ReplayNumberSetting.WINDOW_SECONDS.bounded(replays.getWindowSeconds()),
                ReplayNumberSetting.RADIUS_BLOCKS.bounded(replays.getRadiusBlocks()),
                ReplayNumberSetting.MEMORY_BUDGET_MB.bounded(replays.getMemoryBudgetMb()),
                ReplayAnticheatName.orDefault(replays.getAnticheatName()));
    }

    public boolean recordsEveryPlayer() {
        return replaysEnabled && recordEveryPlayer;
    }

    public boolean startsRecordingAtFlags() {
        return replaysEnabled && anticheatIntegration && recordOnAnticheatFlag;
    }

    public long memoryBudgetBytes() {
        return memoryBudgetBytes(Runtime.getRuntime().maxMemory());
    }

    public int effectiveMemoryBudgetMb() {
        return (int) (memoryBudgetBytes() / MEBIBYTE);
    }

    long memoryBudgetBytes(long maxHeapBytes) {
        return Math.min(memoryBudgetMb * MEBIBYTE, maxHeapBytes / HEAP_SHARE_DIVISOR);
    }

    public boolean sameRecorderLimits(FeatureSettings other) {
        return windowSeconds == other.windowSeconds && radiusBlocks == other.radiusBlocks && memoryBudgetMb == other.memoryBudgetMb;
    }
}
