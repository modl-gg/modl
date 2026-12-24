package gg.modl.backend.livemoderation.settings;

import gg.modl.backend.livemoderation.LiveModerationFailures;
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

    static boolean startsHearingEveryone(LiveModerationSettings current, LiveModerationSettings next) {
        return hearsEveryone(next) && !hearsEveryone(current);
    }

    static void requireReady(LiveModerationSettings current, LiveModerationSettings next, LiveVoiceReadiness readiness,
                             boolean everyoneAllowed, List<AcknowledgementInput> offered) {
        if (turnsOn(current, next)) {
            requireProviderAndAcknowledgement(readiness, offered);
        }
        if (startsHearingEveryone(current, next) && !everyoneAllowed) {
            throw LiveModerationFailures.voiceNotLocal();
        }
    }

    private static boolean hearsEveryone(LiveModerationSettings settings) {
        return settings.voiceMode().processes() && settings.voice().scope() == LiveVoiceScope.EVERYONE;
    }

    private static void requireProviderAndAcknowledgement(LiveVoiceReadiness readiness, List<AcknowledgementInput> offered) {
        if (!readiness.transcriptionReady()) {
            throw TranscriptionFailures.notConfigured();
        }
        boolean offers = offered.stream().anyMatch(input -> input.kind() == AcknowledgementKind.LIVE_TRANSCRIPTION);
        if (!offers && !readiness.acknowledgements().holds(AcknowledgementKind.LIVE_TRANSCRIPTION)) {
            throw SettingsFailures.acknowledgementRequired(AcknowledgementKind.LIVE_TRANSCRIPTION.description());
        }
    }
}
