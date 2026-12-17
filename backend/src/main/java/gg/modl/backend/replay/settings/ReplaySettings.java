package gg.modl.backend.replay.settings;

import gg.modl.minecraft.replay.settings.ReplayAnticheatName;
import gg.modl.minecraft.replay.settings.ReplayNumberSetting;
import org.jspecify.annotations.Nullable;

public record ReplaySettings(
    boolean enabled,
    boolean recordEveryPlayer,
    boolean recordOnAnticheatFlag,
    boolean anticheatIntegration,
    int windowSeconds,
    int radiusBlocks,
    int memoryBudgetMb,
    String anticheatName,
    @Nullable Long choiceMadeAt
) {
    public static final ReplaySettings DEFAULTS =
        new ReplaySettings(false, true, true, false, ReplayNumberSetting.WINDOW_SECONDS.defaultValue(),
            ReplayNumberSetting.RADIUS_BLOCKS.defaultValue(), ReplayNumberSetting.MEMORY_BUDGET_MB.defaultValue(),
            ReplayAnticheatName.DEFAULT, null);

    public ReplaySettings {
        anticheatName = anticheatName == null ? "" : anticheatName.strip();
    }

    public ReplaySettings normalized() {
        return new ReplaySettings(enabled, recordEveryPlayer, recordOnAnticheatFlag, anticheatIntegration,
            ReplayNumberSetting.WINDOW_SECONDS.bounded(windowSeconds),
            ReplayNumberSetting.RADIUS_BLOCKS.bounded(radiusBlocks),
            ReplayNumberSetting.MEMORY_BUDGET_MB.bounded(memoryBudgetMb),
            ReplayAnticheatName.orDefault(anticheatName), choiceMadeAt);
    }

    public boolean choiceMade() {
        return choiceMadeAt != null;
    }

    public ReplaySettings chosenAt(long epochMillis) {
        return new ReplaySettings(enabled, recordEveryPlayer, recordOnAnticheatFlag, anticheatIntegration, windowSeconds,
            radiusBlocks, memoryBudgetMb, anticheatName, epochMillis);
    }
}
