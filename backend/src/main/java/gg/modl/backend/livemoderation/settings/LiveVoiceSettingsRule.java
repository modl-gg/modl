package gg.modl.backend.livemoderation.settings;

import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.transcription.TranscriptionFailures;
import java.util.List;

final class LiveVoiceSettingsRule {
    private LiveVoiceSettingsRule() {
    }

    static boolean turnsOn(LiveModerationSettings current, LiveModerationSettings next) {
        return next.voiceMode().processes() && !current.voiceMode().processes();
    }

    static void requireReady(LiveModerationSettings current, LiveModerationSettings next, LiveVoiceReadiness readiness,
                             List<AcknowledgementInput> offered) {
        if (!turnsOn(current, next)) {
            return;
        }
        if (!readiness.transcriptionReady()) {
            throw TranscriptionFailures.notConfigured();
        }
        boolean offers = offered.stream().anyMatch(input -> input.kind() == AcknowledgementKind.LIVE_TRANSCRIPTION);
        if (!offers && !readiness.acknowledgements().holds(AcknowledgementKind.LIVE_TRANSCRIPTION)) {
            throw SettingsFailures.acknowledgementRequired(AcknowledgementKind.LIVE_TRANSCRIPTION.description());
        }
    }
}
