package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.infrastructure.util.ByteFormatUtil;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import gg.modl.backend.status.StatusContributor;
import gg.modl.backend.status.StatusFact;
import gg.modl.backend.status.StatusItem;
import gg.modl.backend.status.StatusSection;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LiveVoiceStatusFacts implements StatusContributor {
    private final LiveModerationSettingsStore settings;
    private final LiveVoiceCoverage coverage;
    private final SegmentQueue queue;

    @Override
    public StatusSection section() {
        return StatusSection.VOICE;
    }

    @Override
    public List<StatusFact> facts() {
        LiveModerationSettings current = settings.current();
        if (!current.voiceMode().processes()) {
            return List.of(StatusItem.VOICE_LIVE.ok("off"));
        }
        LiveVoiceScope scope = coverage.effective();
        String value = current.voiceMode().name().toLowerCase(Locale.ROOT) + ", " + (scope == LiveVoiceScope.EVERYONE ? "everyone" : "watched players")
            + ", queue " + ByteFormatUtil.formatCompact(queue.bytes()) + " of " + ByteFormatUtil.formatCompact(queue.capacityBytes());
        return List.of(scope == current.voice().scope() ? StatusItem.VOICE_LIVE.ok(value) : StatusItem.VOICE_LIVE.warning(value));
    }
}
