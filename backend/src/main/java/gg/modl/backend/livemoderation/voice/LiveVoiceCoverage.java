package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsService;
import gg.modl.backend.livemoderation.settings.LiveVoiceReadiness;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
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
    private @Nullable Instant behindSince;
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
        Optional<Instant> oldest = queue.oldestReceivedAt();
        Instant since = behindSince;
        if (since == null) {
            if (oldest.isEmpty() || !oldest.get().plus(BACKLOG_LIMIT).isBefore(now)) {
                return LiveVoiceScope.EVERYONE;
            }
            behindSince = now;
            notices.voiceBehind();
            return LiveVoiceScope.WATCHED;
        }
        if (oldest.isPresent() || since.plus(RECOVERY).isAfter(now)) {
            return LiveVoiceScope.WATCHED;
        }
        behindSince = null;
        return LiveVoiceScope.EVERYONE;
    }
}
