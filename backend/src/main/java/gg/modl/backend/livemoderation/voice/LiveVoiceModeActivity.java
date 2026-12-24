package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.voice.settings.LiveVoiceActivity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LiveVoiceModeActivity implements LiveVoiceActivity {
    private final LiveModerationSettingsStore settings;

    @Override
    public boolean active() {
        return settings.current().voiceMode().processes();
    }
}
