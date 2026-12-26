package gg.modl.backend.livemoderation.settings;

import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.transcription.TranscriptionFailures;
import java.util.List;

final class LiveVoiceSettingsRule {
    private LiveVoiceSettingsRule() {
    }

    private static boolean turnsOn(LiveModerationSettings current, LiveModerationSettings next) {
        return next.voiceMode().processes() && !current.voiceMode().processes();
    }

    static boolean startsHearingEveryone(LiveModerationSettings current, LiveModerationSettings next) {
        return hearsEveryone(next) && !hearsEveryone(current);
    }

    static void requireReady(LiveModerationSettings current, LiveModerationSettings next, SettingsFieldGroup group,
                             LiveVoiceReadiness readiness, boolean everyoneAllowed, List<AcknowledgementInput> offered) {
        if (turnsOn(current, next) && !readiness.transcriptionReady()) {
            throw TranscriptionFailures.notConfigured();
        }
        if (group == SettingsFieldGroup.DATA_FLOW && next.voiceMode().processes()) {
            requireAcknowledgement(readiness, offered);
        }
        if (startsHearingEveryone(current, next) && !everyoneAllowed) {
            throw LiveModerationFailures.voiceNotLocal();
        }
    }

    private static boolean hearsEveryone(LiveModerationSettings settings) {
        return settings.voiceMode().processes() && settings.voice().scope() == LiveVoiceScope.EVERYONE;
    }

    private static void requireAcknowledgement(LiveVoiceReadiness readiness, List<AcknowledgementInput> offered) {
        boolean offers = offered.stream().anyMatch(input -> input.kind() == AcknowledgementKind.LIVE_TRANSCRIPTION);
        if (!offers && !readiness.acknowledgements().holds(AcknowledgementKind.LIVE_TRANSCRIPTION)) {
            throw SettingsFailures.acknowledgementRequired(AcknowledgementKind.LIVE_TRANSCRIPTION.description());
        }
    }
}
