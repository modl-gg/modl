package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsService;
import gg.modl.backend.livemoderation.settings.LiveVoiceReadiness;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LiveVoiceCoverage {
    static final Duration BACKLOG_LIMIT = Duration.ofSeconds(LiveModerationSettingsService.SEGMENT_MAX_SECONDS);
    static final Duration RECOVERY = Duration.ofMinutes(5);

    private final LiveVoiceReadiness readiness;
    private final SegmentQueue queue;
    private final LiveModerationNotices notices;
    private final Clock clock;
    private @Nullable Instant watchedOnlyUntil;
    private volatile LiveVoiceScope effective = LiveVoiceScope.WATCHED;

    public LiveVoiceScope effective() {
        return effective;
    }

    synchronized LiveVoiceScope refresh(LiveModerationSettings settings) {
        effective = settings.voiceMode().processes() && settings.voice().scope() == LiveVoiceScope.EVERYONE && readiness.everyoneAllowed()
            ? everyoneUnlessBehind(clock.instant())
            : LiveVoiceScope.WATCHED;
        return effective;
    }

    private LiveVoiceScope everyoneUnlessBehind(Instant now) {
        Instant until = watchedOnlyUntil;
        if (isBehind(now)) {
            if (until == null) {
                notices.voiceBehind();
            }
            watchedOnlyUntil = now.plus(RECOVERY);
            return LiveVoiceScope.WATCHED;
        }
        if (until != null && until.isAfter(now)) {
            return LiveVoiceScope.WATCHED;
        }
        watchedOnlyUntil = null;
        return LiveVoiceScope.EVERYONE;
    }

    private boolean isBehind(Instant now) {
        return queue.oldestReceivedAt().filter(oldest -> oldest.plus(BACKLOG_LIMIT).isBefore(now)).isPresent();
    }
}
