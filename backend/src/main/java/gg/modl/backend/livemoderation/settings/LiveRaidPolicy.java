package gg.modl.backend.livemoderation.settings;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record LiveRaidPolicy(
    int flaggedSharePercent,
    int flaggedFloorPlayers,
    int flaggedWindowSeconds,
    int repeatMinCharacters,
    int repeatPlayers,
    int repeatWindowSeconds,
    LiveRaidAction action,
    @Nullable Integer slowModeSeconds,
    boolean newAccountChatHold
) {
    public static final LiveRaidPolicy DEFAULTS = new LiveRaidPolicy(5, 5, 60, 12, 3, 30, LiveRaidAction.ALERT, null, false);

    public LiveRaidPolicy {
        action = Objects.requireNonNullElse(action, LiveRaidAction.ALERT);
        flaggedSharePercent = clamp(flaggedSharePercent, 1, 100);
        flaggedFloorPlayers = clamp(flaggedFloorPlayers, 2, 1_000);
        flaggedWindowSeconds = clamp(flaggedWindowSeconds, 10, 600);
        repeatMinCharacters = clamp(repeatMinCharacters, 4, 256);
        repeatPlayers = clamp(repeatPlayers, 2, 100);
        repeatWindowSeconds = clamp(repeatWindowSeconds, 5, 600);
        slowModeSeconds = slowModeSeconds == null ? null : clamp(slowModeSeconds, 1, 300);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
