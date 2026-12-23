package gg.modl.backend.livemoderation.settings;

import java.util.Objects;

public record LiveVoicePolicy(LiveVoiceScope scope, WatchedCriteria watched) {
    public static final LiveVoicePolicy DEFAULTS = new LiveVoicePolicy(LiveVoiceScope.WATCHED, WatchedCriteria.DEFAULTS);

    public LiveVoicePolicy {
        scope = Objects.requireNonNullElse(scope, LiveVoiceScope.WATCHED);
        watched = Objects.requireNonNullElse(watched, WatchedCriteria.DEFAULTS);
    }

    public record WatchedCriteria(boolean staffList, boolean liveTextFlags, boolean repeatedReports, boolean recentMutes,
                                  boolean newAccounts) {
        public static final WatchedCriteria DEFAULTS = new WatchedCriteria(true, true, true, true, false);
    }
}
